using Amazon.S3;
using Amazon.S3.Model;

namespace Planner.SyncServer.Storage;

// S3 호환 API를 통해 Cloudflare R2 객체를 UTF-8 텍스트로 읽고 씁니다.
public sealed class R2ObjectStore : IObjectStore, IDisposable
{
    private readonly IAmazonS3 _client;
    private readonly string _bucket;
    private readonly string _prefix;

    // 필수 R2 환경 설정으로 S3 호환 클라이언트를 초기화합니다.
    public R2ObjectStore(IConfiguration configuration)
    {
        var endpoint = configuration["R2_ENDPOINT_URL"];
        if (string.IsNullOrWhiteSpace(endpoint))
            endpoint = $"https://{Required(configuration, "R2_ACCOUNT_ID")}.r2.cloudflarestorage.com";
        if (!Uri.TryCreate(endpoint, UriKind.Absolute, out var uri) || uri.Scheme is not ("http" or "https") ||
            !string.IsNullOrEmpty(uri.UserInfo) || !string.IsNullOrEmpty(uri.Query) || !string.IsNullOrEmpty(uri.Fragment))
            throw new InvalidOperationException("R2_ENDPOINT_URL must be an HTTP(S) endpoint.");
        var accessKeyId = Required(configuration, "R2_ACCESS_KEY_ID");
        var secretAccessKey = Required(configuration, "R2_SECRET_ACCESS_KEY");
        _bucket = Required(configuration, "R2_BUCKET_NAME");
        _prefix = configuration["R2_PREFIX"]?.Trim('/') ?? string.Empty;

        _client = new AmazonS3Client(accessKeyId, secretAccessKey, new AmazonS3Config
        {
            ServiceURL = endpoint,
            ForcePathStyle = true,
            AuthenticationRegion = "auto"
        });
    }

    // 객체 본문을 읽고 객체가 없을 때만 null을 반환합니다.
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

    // 문자열 데이터를 UTF-8 JSON 콘텐츠로 지정해 버킷에 기록합니다.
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

    // 선택한 접두사를 객체 키 앞에 붙여 저장 경로를 구성합니다.
    private string GetKey(string key) =>
        string.IsNullOrEmpty(_prefix) ? key : $"{_prefix}/{key}";

    // 설정이 없으면 필요한 환경 변수 이름을 알려 주며 서버 시작을 중단합니다.
    private static string Required(IConfiguration configuration, string name) =>
        configuration[name] is { Length: > 0 } value
            ? value
            : throw new InvalidOperationException(
                $"{name} 환경 변수를 설정해야 Cloudflare R2 저장소에 연결할 수 있습니다.");
}
