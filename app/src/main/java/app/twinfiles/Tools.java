package app.twinfiles;

import android.app.Dialog;
import android.security.keystore.*;
import android.text.*;
import android.view.Gravity;
import android.webkit.WebView;
import android.widget.*;
import com.android.apksig.ApkSigner;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.regex.*;

final class Tools {
    /** Read-only viewer for text files too big to edit: 64 KB per page. */
    static void pages(MainActivity a, File f) {
        final int size = 64 * 1024;
        int count = (int) Math.max(1, (f.length() + size - 1) / size);
        int[] page = {0};
        TextView text = new TextView(a);
        text.setTypeface(android.graphics.Typeface.MONOSPACE);
        text.setTextSize(12);
        text.setTextIsSelectable(true);
        text.setPadding(32, 16, 32, 16);
        ScrollView scroll = new ScrollView(a);
        scroll.addView(text);
        androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(a).setTitle(f.getName()).setView(scroll)
                .setNeutralButton("Previous", null).setNegativeButton("Next", null).setPositiveButton("Close", null).show();
        Runnable load = () -> {
            try (RandomAccessFile file = new RandomAccessFile(f, "r")) {
                file.seek((long) page[0] * size);
                byte[] buffer = new byte[size];
                int read = Math.max(0, file.read(buffer));
                text.setText(new String(buffer, 0, read, StandardCharsets.UTF_8));
                dialog.setTitle(f.getName() + "  (" + (page[0] + 1) + "/" + count + ")");
                scroll.scrollTo(0, 0);
            } catch (IOException e) { a.toast(e.getMessage()); }
        };
        // set after show() so that paging does not close the window
        dialog.getButton(-3).setOnClickListener(v -> { if (page[0] > 0) { page[0]--; load.run(); } });
        dialog.getButton(-2).setOnClickListener(v -> { if (page[0] < count - 1) { page[0]++; load.run(); } });
        load.run();
    }

    static void viewZip(MainActivity a, File f) {
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(f)) {
            List<String> names = new ArrayList<>();
            for (java.util.zip.ZipEntry e : Collections.list(zip.entries()))
                names.add(e.getName() + "  (" + e.getSize() + " B)");
            new MaterialAlertDialogBuilder(a).setTitle(f.getName()).setItems(names.toArray(new String[0]), null)
                    .setPositiveButton("Close", null).show();
        } catch (IOException e) { a.toast(e.getMessage()); }
    }

    static void html(MainActivity a, File f) {
        Dialog dialog = new Dialog(a, R.style.App);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFitsSystemWindows(true);
        MaterialToolbar bar = new MaterialToolbar(a);
        bar.setTitle(f.getName());
        WebView web = new WebView(a);
        web.getSettings().setAllowFileAccess(true);
        web.getSettings().setBuiltInZoomControls(true);
        web.getSettings().setDisplayZoomControls(false);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setUseWideViewPort(true);
        web.getSettings().setLoadWithOverviewMode(true);
        web.setWebChromeClient(new android.webkit.WebChromeClient());
        web.setWebViewClient(new android.webkit.WebViewClient() {
            @Override public void onReceivedError(WebView view, android.webkit.WebResourceRequest request,
                    android.webkit.WebResourceError error) {
                if (request.isForMainFrame()) a.toast("HTML error: " + error.getDescription());
            }
        });
        bar.getMenu().add("JS on/off").setOnMenuItemClickListener(i -> {
            boolean on = !web.getSettings().getJavaScriptEnabled();
            web.getSettings().setJavaScriptEnabled(on);
            web.reload();
            a.toast(on ? "JavaScript on" : "JavaScript off");
            return true;
        });
        bar.getMenu().add("Edit code").setOnMenuItemClickListener(i -> { dialog.dismiss(); a.edit(f, f); return true; });
        bar.getMenu().add("Close").setOnMenuItemClickListener(i -> { dialog.dismiss(); return true; });
        box.addView(bar);
        box.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
        dialog.setContentView(box);
        dialog.getWindow().setWindowAnimations(android.R.style.Animation_InputMethod);
        dialog.setOnDismissListener(d -> web.destroy());
        try {
            String page = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            String base = android.net.Uri.fromFile(f).toString();
            web.loadDataWithBaseURL(base, page, "text/html", "utf-8", null);
        } catch (IOException e) { a.toast("Could not read: " + e.getMessage()); }
        dialog.show();
    }

    static void svg(MainActivity a, File f) {
        try {
            WebView web = new WebView(a);
            web.getSettings().setBlockNetworkLoads(true);
            web.getSettings().setAllowFileAccess(false);
            web.loadData(android.util.Base64.encodeToString(Files.readAllBytes(f.toPath()), 0), "image/svg+xml", "base64");
            new MaterialAlertDialogBuilder(a).setTitle(f.getName()).setView(web).setPositiveButton("Close", null).show();
        } catch (IOException e) { a.toast(e.getMessage()); }
    }

    static void sign(MainActivity a, File apk) {
        String[] schemes = {"Default (automatic)", "V1", "V1 + V2", "V1 + V2 + V3",
                "V2 (Android 7.0+)", "V2 + V3 (Android 7.0+)", "V3 (Android 9.0+)"};
        File key = new File(a.getFilesDir(), "sign.p12");
        int[] chosen = {0};
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(a)
                .setTitle(key.exists() ? "Sign with imported key" : "Sign with default key")
                .setSingleChoiceItems(schemes, 0, (d, i) -> chosen[0] = i)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Sign", (d, w) -> {
                    if (!key.exists()) a.run(() -> signWith(apk, null, null, chosen[0]));
                    else a.ask("Keystore password", "", pass -> a.run(() -> signWith(apk, key, pass.toCharArray(), chosen[0])));
                });
        if (key.exists()) dialog.setNeutralButton("Remove key", (d, w) -> {
            a.toast(key.delete() ? "Imported key removed" : "Could not remove the key");
        });
        dialog.show();
    }

    static void signWith(File apk, File file, char[] pass, int scheme) throws IOException {
        File out = new File(apk.getParentFile(), apk.getName().replaceAll("(?i)\\.apk$", "") + "_signed.apk");
        if (out.exists()) throw new IOException("Already exists: " + out.getName());
        try {
            KeyStore store = KeyStore.getInstance(file == null ? "AndroidKeyStore" : "PKCS12");
            if (file == null) {
                store.load(null);
                if (!store.containsAlias("less2")) {
                    KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA", "AndroidKeyStore");
                    gen.initialize(new KeyGenParameterSpec.Builder("less2", KeyProperties.PURPOSE_SIGN)
                            .setKeySize(2048)
                            .setDigests(KeyProperties.DIGEST_SHA1, KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA512)
                            .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build());
                    gen.generateKeyPair();
                }
            } else {
                try (InputStream in = Files.newInputStream(file.toPath())) { store.load(in, pass); }
            }
            String alias = file == null ? "less2" : store.aliases().nextElement();
            PrivateKey key = (PrivateKey) store.getKey(alias, pass);
            X509Certificate cert = (X509Certificate) store.getCertificate(alias);
            ApkSigner.SignerConfig config = new ApkSigner.SignerConfig.Builder("CERT", key, List.of(cert)).build();
            ApkSigner.Builder signer = new ApkSigner.Builder(List.of(config)).setInputApk(apk).setOutputApk(out);
            if (scheme > 0) {
                signer.setV1SigningEnabled(scheme <= 3)
                        .setV2SigningEnabled(scheme >= 2 && scheme <= 5)
                        .setV3SigningEnabled(scheme == 3 || scheme >= 5)
                        .setV4SigningEnabled(false);
                // without V1 the package cannot target older Android than the scheme supports
                if (scheme == 4 || scheme == 5) signer.setMinSdkVersion(24);
                if (scheme == 6) signer.setMinSdkVersion(28);
            } else signer.setV4SigningEnabled(false);
            signer.build().sign();
            out.setReadable(true);
        } catch (Exception e) { throw new IOException("Signing failed: " + e.getMessage(), e); }
    }

    static void search(MainActivity a, File dir) {
        a.ask("Search in this folder", "", query -> {
            LinearLayout box = new LinearLayout(a);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(48, 24, 48, 0);
            com.google.android.material.progressindicator.LinearProgressIndicator bar =
                    new com.google.android.material.progressindicator.LinearProgressIndicator(a);
            bar.setIndeterminate(true);
            TextView where = new TextView(a);
            where.setMaxLines(2);
            where.setEllipsize(TextUtils.TruncateAt.START);
            ListView list = new ListView(a);
            ArrayAdapter<String> adapter = new ArrayAdapter<>(a, android.R.layout.simple_list_item_1);
            list.setAdapter(adapter);
            box.addView(bar);
            box.addView(where);
            box.addView(list);
            List<File> found = new ArrayList<>();
            boolean[] stop = {false};
            androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(a).setTitle("Searching…")
                    .setView(box).setPositiveButton("Close", null)
                    .setOnDismissListener(d -> stop[0] = true).show();
            list.setOnItemClickListener((p, v, i, id) -> { dialog.dismiss(); a.reveal(found.get(i).getParentFile()); });
            new Thread(() -> {
                walk(a, dir, query.toLowerCase(Locale.ROOT), stop, new long[1], where, file -> {
                    found.add(file);
                    adapter.add(file.getPath().substring(dir.getPath().length()));
                });
                a.runOnUiThread(() -> {
                    bar.setVisibility(android.view.View.GONE);
                    dialog.setTitle("Found: " + found.size());
                    where.setText(found.isEmpty() ? "Nothing found" : "Done");
                });
            }).start();
        });
    }

    private static void walk(MainActivity a, File dir, String query, boolean[] stop, long[] state,
            TextView where, java.util.function.Consumer<File> hit) {
        File[] files = dir.listFiles();
        if (files == null) return;
        long now = System.currentTimeMillis();
        if (now - state[0] > 80) {
            state[0] = now;
            a.runOnUiThread(() -> where.setText(dir.getPath()));
        }
        for (File f : files) {
            if (stop[0]) return;
            if (f.getName().toLowerCase(Locale.ROOT).contains(query)) a.runOnUiThread(() -> hit.accept(f));
            if (f.isDirectory() && !Files.isSymbolicLink(f.toPath())) walk(a, f, query, stop, state, where, hit);
        }
    }
}
