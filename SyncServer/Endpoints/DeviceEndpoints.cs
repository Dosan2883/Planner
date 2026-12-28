using Planner.SyncServer.Auth;

namespace Planner.SyncServer.Endpoints;

public static class DeviceEndpoints
{
    public static void MapDeviceEndpoints(this WebApplication app)
    {
        app.MapPost("/api/spaces", (RegisterSpace request, DeviceService service) => service.RegisterAsync(request))
            .RequireRateLimiting("create");
        app.MapPost("/api/spaces/recover", (RecoverSpace request, DeviceService service) => service.RecoverAsync(request))
            .RequireRateLimiting("recover");

        var pairing = app.MapGroup("/api/pairing");
        pairing.MapPost("/claim", (ClaimPairing request, PairingService service) => service.ClaimAsync(request))
            .RequireRateLimiting("claim");
        pairing.MapPost("/claim/status", (PollPairing request, PairingService service) => service.PollAsync(request))
            .RequireRateLimiting("poll");

        var primary = pairing.MapGroup("").WithMetadata(new DeviceAccess(Primary: true));
        primary.MapPost("/", (HttpContext ctx, StartPairing request, PairingService service) =>
            service.StartAsync(DeviceIdentity.From(ctx)!, request));
        primary.MapGet("/{id:guid}", (HttpContext ctx, Guid id, PairingService service) =>
            service.GetAsync(DeviceIdentity.From(ctx)!, id));
        primary.MapPost("/{id:guid}/approve", (HttpContext ctx, Guid id, PairingService service) =>
            service.ChangeAsync(DeviceIdentity.From(ctx)!, id, approve: true));
        primary.MapDelete("/{id:guid}", (HttpContext ctx, Guid id, PairingService service) =>
            service.ChangeAsync(DeviceIdentity.From(ctx)!, id, approve: false));

        var devices = app.MapGroup("/api/devices").WithMetadata(new DeviceAccess());
        devices.MapGet("/", (HttpContext ctx, DeviceService service) => service.ListAsync(DeviceIdentity.From(ctx)!));
        devices.MapDelete("/{id:guid}", (HttpContext ctx, Guid id, DeviceService service) =>
            service.RevokeAsync(DeviceIdentity.From(ctx)!, id));
        devices.MapPost("/{id:guid}/promote", (HttpContext ctx, Guid id, DeviceService service) =>
            service.PromoteAsync(DeviceIdentity.From(ctx)!, id)).WithMetadata(new DeviceAccess(Primary: true));
    }
}
