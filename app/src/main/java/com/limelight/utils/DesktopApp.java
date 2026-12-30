package com.limelight.utils;

import android.app.Activity;

import com.limelight.LimeLog;
import com.limelight.binding.PlatformBinding;
import com.limelight.computers.ComputerManagerService;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.NvHTTP;

import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class DesktopApp {
    public interface Result {
        void onApp(NvApp app);
    }

    private DesktopApp() {
    }

    public static NvApp pick(List<NvApp> apps, int runningId) {
        if (runningId != 0) {
            for (NvApp app : apps) {
                if (app.getAppId() == runningId) {
                    return app;
                }
            }
            return new NvApp("app", runningId, false);
        }
        for (NvApp app : apps) {
            if ("desktop".equalsIgnoreCase(app.getAppName().trim())) {
                return app;
            }
        }
        for (NvApp app : apps) {
            if (app.getAppName().toLowerCase(Locale.ROOT).contains("desktop")) {
                return app;
            }
        }
        return null;
    }

    public static void find(Activity activity, ComputerDetails computer,
                            ComputerManagerService.ComputerManagerBinder binder, Result result) {
        File cache = activity.getCacheDir();
        NvApp known = pick(cached(cache, computer), computer.runningGameId);
        ComputerDetails target = new ComputerDetails(computer);
        String uniqueId = binder.getUniqueId();
        if (known != null) {
            result.onApp(known);
        }
        new Thread(() -> {
            List<NvApp> apps = Collections.emptyList();
            try {
                NvHTTP http = new NvHTTP(ServerHelper.getCurrentAddressFromComputer(target), target.httpsPort, uniqueId,
                        target.serverCert, PlatformBinding.getCryptoProvider(activity));
                String raw = http.getAppListRaw();
                apps = NvHTTP.getAppListByReader(new StringReader(raw));
                if (!apps.isEmpty()) {
                    save(cache, target.uuid, raw);
                }
            } catch (IOException | XmlPullParserException e) {
                LimeLog.warning("App list not read: " + e.getMessage());
            }
            if (known == null) {
                NvApp found = pick(apps, target.runningGameId);
                activity.runOnUiThread(() -> result.onApp(found));
            }
        }, "DesktopApp").start();
    }

    public static List<NvApp> cached(File cache, ComputerDetails computer) {
        String raw = computer.rawAppList;
        try {
            if (raw == null || raw.isEmpty()) {
                raw = CacheHelper.readInputStreamToString(CacheHelper.openCacheFileForInput(cache, "applist", computer.uuid));
            }
            return NvHTTP.getAppListByReader(new StringReader(raw));
        } catch (IOException | XmlPullParserException e) {
            return Collections.emptyList();
        }
    }

    private static void save(File cache, String uuid, String raw) throws IOException {
        try (OutputStream out = CacheHelper.openCacheFileForOutput(cache, "applist", uuid)) {
            CacheHelper.writeStringToOutputStream(out, raw);
        }
    }
}
