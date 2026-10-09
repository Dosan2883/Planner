using Amazon.S3;
using Amazon.S3.Model;

namespace Planner.SyncServer.Storage;

public sealed class R2ObjectStore : IR2ObjectStore, IDisposable
{
    private readonly IAmazonS3 _client;
    private readonly string _bucket;
    private readonly string _prefix;

    public R2ObjectStore(IConfiguration configuration)
    {
        var accountId = Required(configuration, "R2_ACCOUNT_ID");
        var accessKeyId = Required(configuration, "R2_ACCESS_KEY_ID");
        var secretAccessKey = Required(configuration, "R2_SECRET_ACCESS_KEY");
        _bucket = Required(configuration, "R2_BUCKET_NAME");
        _prefix = configuration["R2_PREFIX"]?.Trim('/') ?? string.Empty;

        _client = new AmazonS3Client(accessKeyId, secretAccessKey, new AmazonS3Config
        {
            ServiceURL = $"https://{accountId}.r2.cloudflarestorage.com",
            ForcePathStyle = true,
            AuthenticationRegion = "auto"
        });
    }

    public async Task<string?> GetAsync(string key, CancellationToken cancellationToken = default)
    {
        try
        {
            using var response = await _client.GetObjectAsync(new GetObjectRequest
            {
                BucketName = _bucket,
                Key = GetKey(key)
            }, cancellationToken);
            using var reader = new StreamReader(response.ResponseStream);
            return await reader.ReadToEndAsync(cancellationToken);
        }
        catch (AmazonS3Exception exception) when (
            exception.StatusCode == System.Net.HttpStatusCode.NotFound ||
            string.Equals(exception.ErrorCode, "NoSuchKey", StringComparison.Ordinal))
        {
            return null;
        }
    }

    public async Task PutAsync(string key, string content, CancellationToken cancellationToken = default)
    {
        await using var stream = new MemoryStream(System.Text.Encoding.UTF8.GetBytes(content));
        await _client.PutObjectAsync(new PutObjectRequest
        {
            BucketName = _bucket,
            Key = GetKey(key),
            InputStream = stream,
            ContentType = "application/json; charset=utf-8"
        }, cancellationToken);
    }

    public void Dispose() => _client.Dispose();

    private string GetKey(string key) =>
        string.IsNullOrEmpty(_prefix) ? key : $"{_prefix}/{key}";

    private static string Required(IConfiguration configuration, string name) =>
        configuration[name] is { Length: > 0 } value
            ? value
            : throw new InvalidOperationException(
                $"{name} 환경 변수를 설정해야 Cloudflare R2 저장소에 연결할 수 있습니다.");
}
