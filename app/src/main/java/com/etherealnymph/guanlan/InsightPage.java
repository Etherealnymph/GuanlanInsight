package com.etherealnymph.guanlan;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.WebMessage;
import android.webkit.WebMessagePort;
import android.webkit.WebView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/** One origin-bound channel for a single top-level Insight document. */
final class InsightPage {
    private static final Uri ORIGIN = Uri.parse("https://etherealnymph.github.io");
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor();
    private final ContentResolver resolver;
    private final WebView view;
    private WebMessagePort port;
    private boolean closed;

    // Accessed only on WRITER. A partial file is never published to Downloads.
    private Uri pending;
    private OutputStream output;
    private long remaining;

    static boolean accepts(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        return "https".equals(uri.getScheme()) && ORIGIN.getAuthority().equals(uri.getEncodedAuthority())
                && ("/web-projects/insight-space/".equals(uri.getEncodedPath())
                || "/web-projects/insight-space/index.html".equals(uri.getEncodedPath()));
    }

    InsightPage(WebView view) {
        this.view = view;
        resolver = view.getContext().getContentResolver();
        Resources res = view.getResources();
        String book = Base64.encodeToString(raw(res, R.raw.insight_book).getBytes(StandardCharsets.UTF_8),
                Base64.NO_WRAP);
        view.evaluateJavascript(raw(res, R.raw.insight_page).replace("__BOOK__", book), result -> {
            if (closed || !"true".equals(result) || !accepts(view.getUrl())) return;
            WebMessagePort[] channel = view.createWebMessageChannel();
            port = channel[0];
            port.setWebMessageCallback(new WebMessagePort.WebMessageCallback() {
                @Override public void onMessage(WebMessagePort source, WebMessage message) {
                    if (!closed && accepts(view.getUrl())) {
                        WRITER.execute(() -> receive(message.getData()));
                    }
                }
            });
            view.postWebMessage(new WebMessage("insight-markdown-v1",
                    new WebMessagePort[]{channel[1]}), ORIGIN);
        });
    }

    private static String raw(Resources res, int id) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(res.openRawResource(id), StandardCharsets.UTF_8))) {
            return reader.lines().collect(Collectors.joining("\n"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private void receive(String data) {
        try {
            if (data == null || data.length() > 65536 || "abort".equals(data)) throw new IOException();
            if (output == null) {
                String[] header = data.split("\n", -1);
                if (header.length != 2 ||
                        !header[0].matches("insight-space-(all|visible)-\\d{4}-\\d{2}-\\d{2}\\.md")) {
                    throw new IOException();
                }
                remaining = Long.parseLong(header[1]);
                if (remaining <= 0) throw new IOException();
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, header[0]);
                values.put(MediaStore.Downloads.MIME_TYPE, "text/markdown");
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                values.put(MediaStore.Downloads.IS_PENDING, 1);
                pending = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (pending == null) throw new IOException();
                output = resolver.openOutputStream(pending);
                if (output == null) throw new IOException();
            } else {
                byte[] chunk = Base64.decode(data, Base64.NO_WRAP);
                if (chunk.length == 0 || chunk.length > remaining) throw new IOException();
                output.write(chunk);
                remaining -= chunk.length;
                if (remaining == 0) {
                    output.close();
                    output = null;
                    ContentValues done = new ContentValues();
                    done.put(MediaStore.Downloads.IS_PENDING, 0);
                    if (resolver.update(pending, done, null, null) != 1) throw new IOException();
                    pending = null;
                    reply("done", R.string.markdown_saved);
                    return;
                }
            }
            reply("next", 0);
        } catch (IOException | RuntimeException e) {
            discard();
            reply("error", R.string.download_failed);
        }
    }

    private void reply(String status, int message) {
        view.post(() -> {
            if (closed) return;
            port.postMessage(new WebMessage(status));
            if (message != 0) Toast.makeText(view.getContext(), message, Toast.LENGTH_SHORT).show();
        });
    }

    private void discard() {
        if (output != null) {
            try { output.close(); } catch (IOException ignored) { }
            output = null;
        }
        if (pending != null) {
            try { resolver.delete(pending, null, null); } catch (RuntimeException ignored) { }
            pending = null;
        }
    }

    void close() {
        closed = true;
        if (port != null) port.close();
        WRITER.execute(this::discard);
    }
}
