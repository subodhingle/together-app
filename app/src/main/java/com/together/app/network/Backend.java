package com.together.app.network;

import android.content.SharedPreferences;
import com.together.app.data.Event;
import com.together.app.data.Repository;
import java.io.File;
import java.io.IOException;
import okhttp3.*;
import org.json.JSONObject;

public final class Backend {
    private static final MediaType JSON = MediaType.parse("application/json");
    private final SharedPreferences prefs;
    private final OkHttpClient client = new OkHttpClient.Builder().followRedirects(false).build();
    public Backend(SharedPreferences prefs) { this.prefs = prefs; }

    public static JSONObject fields(Object... values) throws Exception {
        JSONObject result = new JSONObject();
        for (int i = 0; i < values.length; i += 2) {
            result.put((String) values[i], values[i + 1] == null ? JSONObject.NULL : values[i + 1]);
        }
        return result;
    }

    public boolean enabled() {
        return !Repository.LOCAL_ROOM.equals(prefs.getString("room", "")) && !prefs.getString("url", "").isEmpty();
    }

    public String request(String method, String path, RequestBody body, String prefer) throws Exception {
        Request request = build(method, path, body, prefer);
        try (Response response = client.newCall(request).execute()) {
            if (response.code() != 401 || path.startsWith("/auth/")) return checked(response);
        }
        String refresh = prefs.getString("refresh", "");
        if (refresh.isEmpty()) throw new IOException("Sign in again");
        saveSession(new JSONObject(json("POST", "/auth/v1/token?grant_type=refresh_token",
                fields("refresh_token", refresh), null)));
        try (Response response = client.newCall(build(method, path, body, prefer)).execute()) {
            return checked(response);
        }
    }

    private Request build(String method, String path, RequestBody body, String prefer) throws IOException {
        if (!enabled()) throw new IOException("Sharing is unavailable in local preview.");
        String key = prefs.getString("key", "");
        Request.Builder builder = new Request.Builder().url(prefs.getString("url", "") + path)
                .method(method, body).header("apikey", key);
        String token = prefs.getString("token", "");
        if (!token.isEmpty() && !path.startsWith("/auth/")) builder.header("Authorization", "Bearer " + token);
        if (prefer != null) builder.header("Prefer", prefer);
        return builder.build();
    }

    private String checked(Response response) throws Exception {
        String body = response.body() == null ? "" : response.body().string();
        if (response.isSuccessful()) return body;
        String message = "Service returned " + response.code();
        String code = "";
        try {
            JSONObject json = new JSONObject(body);
            message = json.optString("msg", json.optString("message", message));
            code = json.optString("error_code", json.optString("code"));
        } catch (org.json.JSONException ignored) { }
        if (response.request().url().encodedPath().equals("/auth/v1/signup")) {
            String problem = signupEmailProblem(code, message);
            if (problem != null) throw new SignupEmailException(problem);
        }
        throw new IOException(message);
    }

    static String signupEmailProblem(String code, String message) {
        if ("over_email_send_rate_limit".equals(code) || "email rate limit exceeded".equalsIgnoreCase(message))
            return "Signup email limit reached";
        if ("email_address_not_authorized".equals(code) || "Email address not authorized".equalsIgnoreCase(message))
            return "Signup email unavailable for this address";
        return null;
    }

    public static final class SignupEmailException extends IOException {
        private SignupEmailException(String message) { super(message); }
    }

    public String json(String method, String path, JSONObject body, String prefer) throws Exception {
        return request(method, path, body == null ? null : RequestBody.create(JSON, body.toString()), prefer);
    }

    public String rpc(String name, JSONObject args) throws Exception {
        return json("POST", "/rest/v1/rpc/" + name, args, null);
    }

    public boolean authenticate(String email, String password, boolean signup) throws Exception {
        String path = signup ? "signup" : "token?grant_type=password";
        JSONObject result = new JSONObject(json("POST", "/auth/v1/" + path,
                fields("email", email, "password", password), null));
        if (!result.has("access_token")) return false;
        saveSession(result);
        return true;
    }

    private void saveSession(JSONObject result) throws Exception {
        prefs.edit().putString("token", result.getString("access_token"))
                .putString("refresh", result.getString("refresh_token"))
                .putString("uid", result.getJSONObject("user").getString("id")).apply();
    }

    public void upload(Event event, File file) throws Exception {
        String type = "photo".equals(event.kind) ? "image/jpeg" :
                "video".equals(event.kind) ? "video/mp4" : "audio/mp4";
        String path = "/storage/v1/object/together/" + event.mediaPath();
        RequestBody body = RequestBody.create(MediaType.parse(type), file);
        try {
            request("POST", path, body, null);
        } catch (IOException failure) {
            // A prior attempt may have uploaded the file before its event was acknowledged.
            Request check = build("GET", "/storage/v1/object/authenticated/together/" + event.mediaPath(), null, null)
                    .newBuilder().header("Range", "bytes=0-0").build();
            try (Response response = client.newCall(check).execute()) {
                if (!response.isSuccessful()) throw failure;
            }
        }
    }

    public void download(Event event, File destination) throws Exception {
        String path = "/storage/v1/object/authenticated/together/" + event.mediaPath();
        Request request = build("GET", path, null, null);
        File temporary = new File(destination.getPath() + ".part");
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) throw new IOException("Media unavailable");
            try (java.io.InputStream input = response.body().byteStream();
                 java.io.FileOutputStream output = new java.io.FileOutputStream(temporary)) {
                byte[] buffer = new byte[16384];
                long size = 0;
                int read;
                while ((read = input.read(buffer)) != -1) {
                    size += read;
                    if (size > 20000000) throw new IOException("Media exceeds limit");
                    output.write(buffer, 0, read);
                }
            }
            if (!temporary.renameTo(destination)) throw new IOException("Unable to store media");
        } finally {
            temporary.delete();
        }
    }
}
