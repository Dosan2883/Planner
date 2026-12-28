using System;
using Microsoft.EntityFrameworkCore.Migrations;

#nullable disable

namespace Planner.SyncServer.Data.Migrations
{
    /// <inheritdoc />
    public partial class InitialMultiUser : Migration
    {
        /// <inheritdoc />
        protected override void Up(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.CreateTable(
                name: "server_invites",
                columns: table => new
                {
                    CodeHash = table.Column<string>(nullable: false),
                    MaxUses = table.Column<int>(nullable: false),
                    UsedCount = table.Column<int>(nullable: false),
                    ExpiresAt = table.Column<long>(nullable: false),
                    RevokedAt = table.Column<long>(nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_server_invites", x => x.CodeHash);
                });

            migrationBuilder.CreateTable(
                name: "spaces",
                columns: table => new
                {
                    Id = table.Column<Guid>(nullable: false),
                    RecoveryKeyHash = table.Column<string>(nullable: false),
                    ImportFingerprint = table.Column<string>(nullable: true),
                    Status = table.Column<string>(nullable: false),
                    CreatedAt = table.Column<long>(nullable: false),
                    LastActivityAt = table.Column<long>(nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_spaces", x => x.Id);
                });

            migrationBuilder.CreateTable(
                name: "calendar_todos",
                columns: table => new
                {
                    SpaceId = table.Column<Guid>(nullable: false),
                    Id = table.Column<Guid>(nullable: false),
                    Version = table.Column<int>(nullable: false),
                    DeletedAt = table.Column<long>(nullable: true),
                    Date = table.Column<DateOnly>(nullable: false),
                    Text = table.Column<string>(nullable: false),
                    Description = table.Column<string>(nullable: false),
                    ColorKey = table.Column<string>(nullable: false),
                    HasTime = table.Column<bool>(nullable: false),
                    StartTime = table.Column<TimeOnly>(nullable: true),
                    DueTime = table.Column<TimeOnly>(nullable: false),
                    IsCompleted = table.Column<bool>(nullable: false),
                    UpdatedAt = table.Column<long>(nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_calendar_todos", x => new { x.SpaceId, x.Id });
                    table.ForeignKey(
                        name: "FK_calendar_todos_spaces_SpaceId",
                        column: x => x.SpaceId,
                        principalTable: "spaces",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "creation_requests",
                columns: table => new
                {
                    SpaceId = table.Column<Guid>(nullable: false),
                    Scope = table.Column<string>(nullable: false),
                    Key = table.Column<Guid>(nullable: false),
                    Response = table.Column<string>(nullable: false),
                    CreatedAt = table.Column<long>(nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_creation_requests", x => new { x.SpaceId, x.Scope, x.Key });
                    table.ForeignKey(
                        name: "FK_creation_requests_spaces_SpaceId",
                        column: x => x.SpaceId,
                        principalTable: "spaces",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "devices",
                columns: table => new
                {
                    Id = table.Column<Guid>(nullable: false),
                    SpaceId = table.Column<Guid>(nullable: false),
                    Name = table.Column<string>(nullable: false),
                    Platform = table.Column<string>(nullable: false),
                    Role = table.Column<string>(nullable: false),
                    TokenHash = table.Column<string>(nullable: false),
                    CreatedAt = table.Column<long>(nullable: false),
                    LastSeenAt = table.Column<long>(nullable: false),
                    RevokedAt = table.Column<long>(nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_devices", x => x.Id);
                    table.ForeignKey(
                        name: "FK_devices_spaces_SpaceId",
                        column: x => x.SpaceId,
                        principalTable: "spaces",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "notes",
                columns: table => new
                {
                    SpaceId = table.Column<Guid>(nullable: false),
                    Id = table.Column<Guid>(nullable: false),
                    Version = table.Column<int>(nullable: false),
                    DeletedAt = table.Column<long>(nullable: true),
                    Text = table.Column<string>(nullable: false),
                    UpdatedAt = table.Column<long>(nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_notes", x => new { x.SpaceId, x.Id });
                    table.ForeignKey(
                        name: "FK_notes_spaces_SpaceId",
                        column: x => x.SpaceId,
                        principalTable: "spaces",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "calendar_subtasks",
                columns: table => new
                {
                    SpaceId = table.Column<Guid>(nullable: false),
                    TodoId = table.Column<Guid>(nullable: false),
                    Id = table.Column<Guid>(nullable: false),
                    Text = table.Column<string>(nullable: false),
                    DueDate = table.Column<DateOnly>(nullable: false),
                    DueTime = table.Column<TimeOnly>(nullable: false),
                    IsCompleted = table.Column<bool>(nullable: false),
                    UpdatedAt = table.Column<long>(nullable: false)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_calendar_subtasks", x => new { x.SpaceId, x.TodoId, x.Id });
                    table.ForeignKey(
                        name: "FK_calendar_subtasks_calendar_todos_SpaceId_TodoId",
                        columns: x => new { x.SpaceId, x.TodoId },
                        principalTable: "calendar_todos",
                        principalColumns: new[] { "SpaceId", "Id" },
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateTable(
                name: "pairing_sessions",
                columns: table => new
                {
                    Id = table.Column<Guid>(nullable: false),
                    SpaceId = table.Column<Guid>(nullable: false),
                    CreatedByDeviceId = table.Column<Guid>(nullable: false),
                    CodeHash = table.Column<string>(nullable: false),
                    ClaimHash = table.Column<string>(nullable: true),
                    ManualLocatorHash = table.Column<string>(nullable: true),
                    Mode = table.Column<string>(nullable: false),
                    Status = table.Column<string>(nullable: false),
                    PendingDeviceName = table.Column<string>(nullable: true),
                    PendingPlatform = table.Column<string>(nullable: true),
                    FailedAttempts = table.Column<int>(nullable: false),
                    ExpiresAt = table.Column<long>(nullable: false),
                    UsedAt = table.Column<long>(nullable: true)
                },
                constraints: table =>
                {
                    table.PrimaryKey("PK_pairing_sessions", x => x.Id);
                    table.ForeignKey(
                        name: "FK_pairing_sessions_devices_CreatedByDeviceId",
                        column: x => x.CreatedByDeviceId,
                        principalTable: "devices",
                        principalColumn: "Id");
                    table.ForeignKey(
                        name: "FK_pairing_sessions_spaces_SpaceId",
                        column: x => x.SpaceId,
                        principalTable: "spaces",
                        principalColumn: "Id",
                        onDelete: ReferentialAction.Cascade);
                });

            migrationBuilder.CreateIndex(
                name: "IX_calendar_todos_SpaceId_Date",
                table: "calendar_todos",
                columns: new[] { "SpaceId", "Date" });

            migrationBuilder.CreateIndex(
                name: "IX_calendar_todos_SpaceId_UpdatedAt",
                table: "calendar_todos",
                columns: new[] { "SpaceId", "UpdatedAt" });

            migrationBuilder.CreateIndex(
                name: "IX_devices_SpaceId",
                table: "devices",
                column: "SpaceId",
                unique: true,
                filter: "\"Role\" = 'primary' AND \"RevokedAt\" IS NULL");

            migrationBuilder.CreateIndex(
                name: "IX_devices_TokenHash",
                table: "devices",
                column: "TokenHash",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_notes_SpaceId_UpdatedAt",
                table: "notes",
                columns: new[] { "SpaceId", "UpdatedAt" });

            migrationBuilder.CreateIndex(
                name: "IX_pairing_sessions_ClaimHash",
                table: "pairing_sessions",
                column: "ClaimHash",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_pairing_sessions_CodeHash",
                table: "pairing_sessions",
                column: "CodeHash",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_pairing_sessions_CreatedByDeviceId",
                table: "pairing_sessions",
                column: "CreatedByDeviceId");

            migrationBuilder.CreateIndex(
                name: "IX_pairing_sessions_ManualLocatorHash",
                table: "pairing_sessions",
                column: "ManualLocatorHash",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_pairing_sessions_SpaceId",
                table: "pairing_sessions",
                column: "SpaceId");

            migrationBuilder.CreateIndex(
                name: "IX_spaces_ImportFingerprint",
                table: "spaces",
                column: "ImportFingerprint",
                unique: true);

            migrationBuilder.CreateIndex(
                name: "IX_spaces_RecoveryKeyHash",
                table: "spaces",
                column: "RecoveryKeyHash",
                unique: true);
        }

        /// <inheritdoc />
        protected override void Down(MigrationBuilder migrationBuilder)
        {
            migrationBuilder.DropTable(
                name: "calendar_subtasks");

            migrationBuilder.DropTable(
                name: "creation_requests");

            migrationBuilder.DropTable(
                name: "notes");

            migrationBuilder.DropTable(
                name: "pairing_sessions");

            migrationBuilder.DropTable(
                name: "server_invites");

            migrationBuilder.DropTable(
                name: "calendar_todos");

            migrationBuilder.DropTable(
                name: "devices");

            migrationBuilder.DropTable(
                name: "spaces");
        }
    }
}
