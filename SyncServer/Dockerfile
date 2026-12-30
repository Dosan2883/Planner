FROM --platform=$BUILDPLATFORM mcr.microsoft.com/dotnet/sdk:8.0 AS build
ENV DOTNET_CLI_TELEMETRY_OPTOUT=1 \
    DOTNET_NOLOGO=1
WORKDIR /src
COPY Planner.SyncServer.csproj ./
RUN dotnet restore
COPY . ./
RUN dotnet publish --no-restore -c Release -p:UseAppHost=false -o /out

FROM mcr.microsoft.com/dotnet/aspnet:8.0
ENV DOTNET_CLI_TELEMETRY_OPTOUT=1 \
    ASPNETCORE_URLS=http://0.0.0.0:5050
WORKDIR /app
COPY --from=build /out ./
USER $APP_UID
EXPOSE 5050
HEALTHCHECK --interval=30s --timeout=5s --start-period=20s --retries=3 \
    CMD ["dotnet", "Planner.SyncServer.dll", "healthcheck"]
ENTRYPOINT ["dotnet", "Planner.SyncServer.dll"]
