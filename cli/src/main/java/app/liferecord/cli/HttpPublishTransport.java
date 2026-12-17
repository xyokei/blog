package app.liferecord.cli;

import app.liferecord.core.EntryPayload;
import app.liferecord.core.PublishResult;
import app.liferecord.core.PublishTransport;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 通过 {@code PUT /api/entries/{slug}} 发布。认证使用 Publish_Token。 */
final class HttpPublishTransport implements PublishTransport {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final String apiBase;
    private final String token;

    HttpPublishTransport(String apiBase, String token) {
        this.apiBase = apiBase.endsWith("/") ? apiBase.substring(0, apiBase.length() - 1) : apiBase;
        this.token = token;
    }

    @Override
    public PublishResult put(EntryPayload payload) {
        try {
            URI uri = URI.create(apiBase + "/api/entries/" + URLEncoder.encode(payload.slug(), StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("Authorization", "Bearer " + token)
                    .PUT(HttpRequest.BodyPublishers.ofString(MAPPER.writeValueAsString(payload)))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 200 || status == 201) {
                return new PublishResult.Success(status == 201 ? "created" : resultOf(response.body()));
            }
            return new PublishResult.Failure("HTTP " + status + describe(response.body()));
        } catch (IOException e) {
            return new PublishResult.Failure("network error: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new PublishResult.Failure("interrupted");
        }
    }

    @Override
    public PublishResult delete(String entryId) {
        try {
            URI uri = URI.create(apiBase + "/api/entries/by-id/" + URLEncoder.encode(entryId, StandardCharsets.UTF_8));
            HttpRequest request = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(30))
                    .header("Authorization", "Bearer " + token)
                    .DELETE()
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 204) {
                return new PublishResult.Success("hidden (removed from server)");
            }
            if (status == 404) {
                return new PublishResult.Success("hidden (not on server)");
            }
            return new PublishResult.Failure("HTTP " + status + describe(response.body()));
        } catch (IOException e) {
            return new PublishResult.Failure("network error: " + e.getClass().getSimpleName()
                    + (e.getMessage() == null ? "" : " (" + e.getMessage() + ")"));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new PublishResult.Failure("interrupted");
        }
    }

    private static String resultOf(String body) {
        try {
            JsonNode result = MAPPER.readTree(body).get("result");
            return result != null && result.isString() ? result.stringValue() : "ok";
        } catch (RuntimeException e) {
            return "ok";
        }
    }

    /** 从 problem+json 中取出 detail 与出错字段;不是 JSON 时(Gateway 的响应)不附加内容。 */
    private static String describe(String body) {
        try {
            JsonNode root = MAPPER.readTree(body);
            StringBuilder sb = new StringBuilder();
            JsonNode detail = root.get("detail");
            if (detail != null && detail.isString()) {
                sb.append(": ").append(detail.stringValue());
            }
            JsonNode errors = root.get("errors");
            if (errors != null && errors.size() > 1) {
                for (int i = 0; i < errors.size(); i++) {
                    JsonNode e = errors.get(i);
                    JsonNode field = e.get("field");
                    JsonNode message = e.get("message");
                    if (field != null && message != null) {
                        sb.append("\n      - ").append(field.stringValue()).append(": ").append(message.stringValue());
                    }
                }
            }
            return sb.toString();
        } catch (RuntimeException e) {
            return "";
        }
    }
}
