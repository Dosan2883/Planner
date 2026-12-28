using Microsoft.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore.Storage;
using Planner.SyncServer.Models;

namespace Planner.SyncServer.Data;

public sealed class PlannerDb(DbContextOptions<PlannerDb> options) : DbContext(options)
{
    public DbSet<Space> Spaces => Set<Space>();
    public DbSet<Device> Devices => Set<Device>();
    public DbSet<PairingSession> PairingSessions => Set<PairingSession>();
    public DbSet<ServerInvite> ServerInvites => Set<ServerInvite>();
    public DbSet<Note> Notes => Set<Note>();
    public DbSet<CalendarTodo> Todos => Set<CalendarTodo>();
    public DbSet<CalendarSubtask> Subtasks => Set<CalendarSubtask>();
    public DbSet<CreationRequest> CreationRequests => Set<CreationRequest>();

    protected override void OnModelCreating(ModelBuilder model)
    {
        model.Entity<Space>().ToTable("spaces").HasIndex(x => x.RecoveryKeyHash).IsUnique();
        model.Entity<Space>().HasIndex(x => x.ImportFingerprint).IsUnique();
        model.Entity<ServerInvite>().ToTable("server_invites").HasKey(x => x.CodeHash);
        var devices = model.Entity<Device>().ToTable("devices");
        devices.HasIndex(x => x.TokenHash).IsUnique();
        devices.HasIndex(x => x.SpaceId).IsUnique()
            .HasFilter("\"Role\" = 'primary' AND \"RevokedAt\" IS NULL");
        devices.HasOne<Space>().WithMany().HasForeignKey(x => x.SpaceId);

        var pairing = model.Entity<PairingSession>().ToTable("pairing_sessions");
        pairing.HasIndex(x => x.CodeHash).IsUnique();
        pairing.HasIndex(x => x.ClaimHash).IsUnique();
        pairing.HasIndex(x => x.ManualLocatorHash).IsUnique();
        pairing.HasOne<Space>().WithMany().HasForeignKey(x => x.SpaceId);
        pairing.HasOne<Device>().WithMany().HasForeignKey(x => x.CreatedByDeviceId)
            .OnDelete(DeleteBehavior.NoAction);

        var notes = model.Entity<Note>().ToTable("notes");
        notes.HasKey(x => new { x.SpaceId, x.Id });
        notes.HasIndex(x => new { x.SpaceId, x.UpdatedAt });
        notes.HasOne<Space>().WithMany().HasForeignKey(x => x.SpaceId);

        var todos = model.Entity<CalendarTodo>().ToTable("calendar_todos");
        todos.HasKey(x => new { x.SpaceId, x.Id });
        todos.HasIndex(x => new { x.SpaceId, x.Date });
        todos.HasIndex(x => new { x.SpaceId, x.UpdatedAt });
        todos.HasOne<Space>().WithMany().HasForeignKey(x => x.SpaceId);
        todos.HasMany(x => x.Subtasks).WithOne().HasForeignKey(x => new { x.SpaceId, x.TodoId });

        var subtasks = model.Entity<CalendarSubtask>().ToTable("calendar_subtasks");
        subtasks.HasKey(x => new { x.SpaceId, x.TodoId, x.Id });

        var requests = model.Entity<CreationRequest>().ToTable("creation_requests");
        requests.HasKey(x => new { x.SpaceId, x.Scope, x.Key });
        requests.HasOne<Space>().WithMany().HasForeignKey(x => x.SpaceId);

        // UTC ticks preserve ordering and precision on both providers, including SQLite.
        foreach (var entity in model.Model.GetEntityTypes())
        foreach (var property in entity.GetProperties().Where(p =>
                     p.ClrType == typeof(DateTimeOffset) || p.ClrType == typeof(DateTimeOffset?)))
            property.SetValueConverter(new Microsoft.EntityFrameworkCore.Storage.ValueConversion
                .ValueConverter<DateTimeOffset, long>(date => date.UtcTicks, ticks => new DateTimeOffset(ticks, TimeSpan.Zero)));
    }

    // Obtain a write lock before reading mutable state. PostgreSQL locks only this space.
    public async Task<IDbContextTransaction> LockSpaceAsync(Guid spaceId)
    {
        var transaction = await Database.BeginTransactionAsync();
        try
        {
            var now = DateTimeOffset.UtcNow;
            await Spaces.Where(x => x.Id == spaceId)
                .ExecuteUpdateAsync(set => set.SetProperty(x => x.LastActivityAt, now));
            return transaction;
        }
        catch
        {
            await transaction.DisposeAsync();
            throw;
        }
    }
}
