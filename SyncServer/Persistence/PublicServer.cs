using System.Net;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.HttpOverrides;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.EntityFrameworkCore;
using Planner.SyncServer.Auth;
using Planner.SyncServer.Endpoints;
using Planner.SyncServer.Repositories;

namespace Planner.SyncServer.Data;

public sealed record PublicServerOptions(string PublicOrigin, string Pepper);

public static class PublicServer
{
    public static void Configure(WebApplicationBuilder builder)
    {
        var config = builder.Configuration;
        var origin = config["PLANNER_PUBLIC_URL"];
        if (!Uri.TryCreate(origin, UriKind.Absolute, out var uri) || uri.Scheme != "https" ||
            uri.PathAndQuery != "/" || uri.Fragment.Length != 0 || uri.UserInfo.Length != 0)
            throw new InvalidOperationException("PLANNER_PUBLIC_URL must be an HTTPS origin.");
        if (config["PLANNER_SERVER_PEPPER"] is not { Length: >= 32 } pepper)
            throw new InvalidOperationException("PLANNER_SERVER_PEPPER must contain at least 32 characters.");
        if (config["PLANNER_SPACE_CREATE_MODE"] is not (null or "open" or "invite_only"))
            throw new InvalidOperationException("Invalid PLANNER_SPACE_CREATE_MODE.");

        builder.Services.AddSingleton(new PublicServerOptions(uri.GetLeftPart(UriPartial.Authority), pepper));
        builder.Services.AddDbContext<PlannerDb>(options =>
        {
            var connection = config["DB_CONNECTION_STRING"];
            switch (config["PLANNER_DB_PROVIDER"] ?? "postgres")
            {
                case "sqlite":
                    options.UseSqlite(connection ?? "Data Source=planner.db;Foreign Keys=True");
                    break;
                case "postgres":
                    options.UseNpgsql(ResolvePostgresConnection(config));
                    break;
                default:
                    throw new InvalidOperationException("Invalid PLANNER_DB_PROVIDER.");
            }
        });

        builder.WebHost.ConfigureKestrel(options => options.Limits.MaxRequestBodySize = 1024 * 1024);
        // Request paths may contain identifiers and framework errors can include request payloads.
        builder.Logging.AddFilter("Microsoft.AspNetCore", LogLevel.Error);
        builder.Logging.AddFilter("Microsoft.EntityFrameworkCore.Database.Command", LogLevel.None);
        builder.Services.AddScoped<INoteRepository, EfNoteRepository>();
        builder.Services.AddScoped<ICalendarTodoRepository, EfCalendarTodoRepository>();
        builder.Services.AddHttpContextAccessor();
        builder.Services.AddScoped<RelationalWrites>();
        builder.Services.AddScoped<DeviceService>();
        builder.Services.AddScoped<PairingService>();
        builder.Services.AddHostedService<ExpiredDataCleanup>();
        builder.Services.Configure<ForwardedHeadersOptions>(options =>
        {
            options.ForwardedHeaders = ForwardedHeaders.XForwardedFor | ForwardedHeaders.XForwardedProto;
            options.ForwardLimit = 1;
            if (config["PLANNER_TRUSTED_PROXY"] is { Length: > 0 } proxies)
            {
                options.KnownProxies.Clear();
                options.KnownNetworks.Clear();
                foreach (var entry in proxies.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
                {
                    var slash = entry.IndexOf('/');
                    if (slash >= 0)
                    {
                        var prefix = IPAddress.Parse(entry[..slash]);
                        var maxBits = prefix.AddressFamily == System.Net.Sockets.AddressFamily.InterNetwork ? 32 : 128;
                        if (!int.TryParse(entry[(slash + 1)..], out var prefixLength) || prefixLength < 0 || prefixLength > maxBits)
                            throw new InvalidOperationException($"Invalid PLANNER_TRUSTED_PROXY CIDR: {entry}");
                        options.KnownNetworks.Add(new Microsoft.AspNetCore.HttpOverrides.IPNetwork(prefix, prefixLength));
                    }
                    else
                    {
                        options.KnownProxies.Add(IPAddress.Parse(entry));
                    }
                }
            }
        });
        builder.Services.AddRateLimiter(options =>
        {
            options.RejectionStatusCode = StatusCodes.Status429TooManyRequests;
            options.AddPolicy("create", ctx => Window(Ip(ctx), 3, TimeSpan.FromHours(1)));
            options.AddPolicy("recover", ctx => Window(Ip(ctx), 5, TimeSpan.FromMinutes(1)));
            options.AddPolicy("claim", ctx => Window(Ip(ctx), 6, TimeSpan.FromMinutes(1)));
            options.AddPolicy("poll", ctx => Window(Ip(ctx), 60, TimeSpan.FromMinutes(1)));
            var deviceLimiter = PartitionedRateLimiter.Create<HttpContext, string>(ctx =>
                DeviceIdentity.From(ctx) is { } identity
                    ? Window(identity.DeviceId.ToString(), 120, TimeSpan.FromMinutes(1))
                    : RateLimitPartition.GetNoLimiter("anonymous"));
            var spaceLimiter = PartitionedRateLimiter.Create<HttpContext, string>(ctx =>
                DeviceIdentity.From(ctx) is { } identity
                    ? Window(identity.SpaceId.ToString(), 120, TimeSpan.FromMinutes(1))
                    : RateLimitPartition.GetNoLimiter("anonymous"));
            options.GlobalLimiter = PartitionedRateLimiter.CreateChained(deviceLimiter, spaceLimiter);
        });
    }

    public static async Task InitializeAsync(WebApplication app)
    {
        using var scope = app.Services.CreateScope();
        var db = scope.ServiceProvider.GetRequiredService<PlannerDb>();
        await db.Database.MigrateAsync();
        if (db.Database.IsSqlite())
            await db.Database.ExecuteSqlRawAsync("PRAGMA journal_mode=WAL;");
    }

    public static void Use(WebApplication app)
    {
        var beforeAuthLimiter = PartitionedRateLimiter.Create<HttpContext, string>(ctx => Window(Ip(ctx), 240, TimeSpan.FromMinutes(1)));
        app.Lifetime.ApplicationStopped.Register(beforeAuthLimiter.Dispose);
        app.UseForwardedHeaders();
        app.Use(async (ctx, next) =>
        {
            using var lease = await beforeAuthLimiter.AcquireAsync(ctx, 1, ctx.RequestAborted);
            if (!lease.IsAcquired) { ctx.Response.StatusCode = StatusCodes.Status429TooManyRequests; return; }
            await next();
        });
        app.Use(async (ctx, next) =>
        {
            if (!ctx.Request.IsHttps && ctx.Request.Path != "/health")
            {
                ctx.Response.StatusCode = StatusCodes.Status400BadRequest;
                return;
            }

            var started = System.Diagnostics.Stopwatch.GetTimestamp();
            ctx.Response.Headers.CacheControl = "no-store";
            try { await next(); }
            catch (UnauthorizedDeviceException)
            {
                ctx.Response.Headers.WWWAuthenticate = "Bearer";
                ctx.Response.StatusCode = StatusCodes.Status401Unauthorized;
            }
            catch (VersionConflictException error)
            {
                await Results.Conflict(new { message = "다른 기기에서 변경했습니다.", current = error.Current }).ExecuteAsync(ctx);
            }
            catch (CalendarValidationException error)
            {
                await Results.BadRequest(new { message = error.Message }).ExecuteAsync(ctx);
            }
            catch (SpaceQuotaException)
            {
                await Results.Json(new { message = "공간 저장 한도에 도달했습니다." }, statusCode: 409).ExecuteAsync(ctx);
            }
            catch (BadHttpRequestException error) when (!ctx.Response.HasStarted)
            {
                ctx.Response.StatusCode = error.StatusCode;
            }
            catch (OperationCanceledException) when (ctx.RequestAborted.IsCancellationRequested) { }
            catch (Exception error) when (!ctx.Response.HasStarted)
            {
                app.Logger.LogError("Request {RequestId} failed ({ErrorType}).", ctx.TraceIdentifier, error.GetBaseException().GetType().Name);
                ctx.Response.StatusCode = StatusCodes.Status500InternalServerError;
            }
            finally
            {
                var identity = DeviceIdentity.From(ctx);
                app.Logger.LogInformation(
                    "Request {RequestId} space {SpaceId} device {DeviceId} status {Status} elapsed {ElapsedMs} ms",
                    ctx.TraceIdentifier, identity?.SpaceId, identity?.DeviceId, ctx.Response.StatusCode,
                    System.Diagnostics.Stopwatch.GetElapsedTime(started).TotalMilliseconds);
            }
        });
        app.UseRouting();
        app.Use(DeviceIdentity.AuthenticateAsync);
        app.UseRateLimiter();
        app.MapDeviceEndpoints();
    }

    private static string ResolvePostgresConnection(IConfiguration config)
    {
        if (config["DB_CONNECTION_STRING"] is { Length: > 0 } explicitConnection)
            return explicitConnection;
        if (config["POSTGRES_PASSWORD"] is not { Length: > 0 } password)
            throw new InvalidOperationException("DB_CONNECTION_STRING or POSTGRES_PASSWORD is required.");
        var builder = new Npgsql.NpgsqlConnectionStringBuilder
        {
            Host = string.IsNullOrWhiteSpace(config["POSTGRES_HOST"]) ? "postgres" : config["POSTGRES_HOST"],
            Database = string.IsNullOrWhiteSpace(config["POSTGRES_DB"]) ? "planner" : config["POSTGRES_DB"],
            Username = string.IsNullOrWhiteSpace(config["POSTGRES_USER"]) ? "planner" : config["POSTGRES_USER"],
            Password = password
        };
        if (int.TryParse(config["POSTGRES_PORT"], out var port) && port is > 0 and <= 65535)
            builder.Port = port;
        return builder.ConnectionString;
    }

    private static string Ip(HttpContext ctx)
    {
        var ip = ctx.Connection.RemoteIpAddress;
        if (ip is null) return "unknown";
        if (ip.IsIPv4MappedToIPv6) ip = ip.MapToIPv4();
        if (ip.AddressFamily == System.Net.Sockets.AddressFamily.InterNetworkV6)
        {
            var bytes = ip.GetAddressBytes();
            Array.Clear(bytes, 8, 8);
            ip = new IPAddress(bytes);
        }
        return ip.ToString();
    }

    private static RateLimitPartition<string> Window(string key, int permits, TimeSpan duration) =>
        RateLimitPartition.GetFixedWindowLimiter(key, _ => new FixedWindowRateLimiterOptions
        {
            PermitLimit = permits, Window = duration, QueueLimit = 0
        });
}
