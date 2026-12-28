namespace Planner.SyncServer.Data;

public sealed class Space
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public string RecoveryKeyHash { get; set; } = "";
    public string? ImportFingerprint { get; set; }
    public string Status { get; set; } = "active";
    public DateTimeOffset CreatedAt { get; set; } = DateTimeOffset.UtcNow;
    public DateTimeOffset LastActivityAt { get; set; } = DateTimeOffset.UtcNow;
}

public sealed class Device
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public Guid SpaceId { get; set; }
    public string Name { get; set; } = "";
    public string Platform { get; set; } = "";
    public string Role { get; set; } = "secondary";
    public string TokenHash { get; set; } = "";
    public DateTimeOffset CreatedAt { get; set; } = DateTimeOffset.UtcNow;
    public DateTimeOffset LastSeenAt { get; set; } = DateTimeOffset.UtcNow;
    public DateTimeOffset? RevokedAt { get; set; }
}

public sealed class PairingSession
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public Guid SpaceId { get; set; }
    public Guid CreatedByDeviceId { get; set; }
    public string CodeHash { get; set; } = "";
    public string? ManualLocatorHash { get; set; }
    public string? ClaimHash { get; set; }
    public string Mode { get; set; } = "";
    public string Status { get; set; } = "pending";
    public string? PendingDeviceName { get; set; }
    public string? PendingPlatform { get; set; }
    public int FailedAttempts { get; set; }
    public DateTimeOffset ExpiresAt { get; set; }
    public DateTimeOffset? UsedAt { get; set; }
}

public sealed class ServerInvite
{
    public string CodeHash { get; set; } = "";
    public int MaxUses { get; set; }
    public int UsedCount { get; set; }
    public DateTimeOffset ExpiresAt { get; set; }
    public DateTimeOffset? RevokedAt { get; set; }
}

public sealed class CreationRequest
{
    public Guid SpaceId { get; set; }
    public string Scope { get; set; } = "";
    public Guid Key { get; set; }
    public string Response { get; set; } = "";
    public DateTimeOffset CreatedAt { get; set; } = DateTimeOffset.UtcNow;
}
