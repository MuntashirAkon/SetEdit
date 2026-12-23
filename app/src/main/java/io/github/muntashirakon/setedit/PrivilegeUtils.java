package io.github.muntashirakon.setedit;

import android.content.Context;
import android.content.pm.PackageManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.topjohnwu.superuser.Shell;

import rikka.shizuku.Shizuku;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.List;

public final class PrivilegeUtils {
    public static final int SHIZUKU_PERMISSION_REQUEST_CODE = 1001;
    public static final String PREF_ACCESS_MODE = "access_mode";
    public static final String ACCESS_MODE_ROOT = "root";
    public static final String ACCESS_MODE_SHIZUKU = "shizuku";
    public static final String ACCESS_MODE_ADB = "adb";

    public static boolean hasRoot() {
        return Boolean.TRUE.equals(Shell.isAppGrantedRoot());
    }

    public static boolean hasRoot(@NonNull Context context) {
        return ACCESS_MODE_ROOT.equals(context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
                .getString(PREF_ACCESS_MODE, null)) && hasRoot();
    }

    public static boolean hasShizuku() {
        return Shizuku.pingBinder();
    }

    public static boolean hasShizukuPermission() {
        return hasShizuku() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
    }

    public static void requestShizukuPermission() {
        if (hasShizuku()) {
            Shizuku.requestPermission(SHIZUKU_PERMISSION_REQUEST_CODE);
        }
    }

    public static boolean executeWithShizuku(@NonNull String command) {
        if (!hasShizukuPermission()) return false;
        Process process = null;
        try {
            process = Shizuku.newProcess(new String[]{"sh", "-c", command}, null, null);
            int exitCode = process.waitFor();
            return exitCode == 0;
        } catch (Throwable th) {
            th.printStackTrace();
            return false;
        } finally {
            if (process != null) process.destroy();
        }
    }

    public static boolean grantSecureSettingsWithShizuku(@NonNull Context context) {
        return executeWithShizuku("pm grant " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS");
    }

    public static boolean executeWithRoot(@NonNull String command) {
        if (!hasRoot()) return false;
        Shell.Result result = Shell.cmd(command).exec();
        return result.isSuccess();
    }

    public static boolean grantSecureSettingsWithRoot(@NonNull Context context) {
        return executeWithRoot("pm grant " + context.getPackageName()
                + " android.permission.WRITE_SECURE_SETTINGS");
    }

    @NonNull
    public static CommandResult executeTerminalCommand(@NonNull Context context, @NonNull String command) {
        String mode = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)
                .getString(PREF_ACCESS_MODE, null);
        if (ACCESS_MODE_ROOT.equals(mode)) {
            if (!hasRoot()) return new CommandResult(false, "", "Root access is not available.");
            try {
                Shell.Result result = Shell.cmd(command).exec();
                return new CommandResult(result.isSuccess(), joinLines(result.getOut()), joinLines(result.getErr()));
            } catch (Throwable th) {
                th.printStackTrace();
                return new CommandResult(false, "", th.getMessage() == null ? th.toString() : th.getMessage());
            }
        }
        if (ACCESS_MODE_SHIZUKU.equals(mode)) {
            if (!hasShizukuPermission()) {
                return new CommandResult(false, "", "Shizuku permission is not available.");
            }
            return executeTerminalCommandWithShizuku(command);
        }
        return new CommandResult(false, "", "Select Root or Shizuku in Settings to use Terminal.");
    }

    @NonNull
    private static CommandResult executeTerminalCommandWithShizuku(@NonNull String command) {
        Process process = null;
        try {
            process = Shizuku.newProcess(new String[]{"sh", "-c", command + " 2>&1"}, null, null);
            process.getOutputStream().close();
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (InputStream input = process.getInputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                }
            }
            int exitCode = process.waitFor();
            return new CommandResult(exitCode == 0,
                    output.toString(Charset.forName("UTF-8").name()), "");
        } catch (Throwable th) {
            th.printStackTrace();
            return new CommandResult(false, "", th.getMessage() == null ? th.toString() : th.getMessage());
        } finally {
            if (process != null) process.destroy();
        }
    }

    @NonNull
    private static String joinLines(@Nullable List<String> lines) {
        if (lines == null || lines.isEmpty()) return "";
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            if (builder.length() > 0) builder.append('\n');
            builder.append(line);
        }
        return builder.toString();
    }

    public static final class CommandResult {
        public final boolean successful;
        @NonNull
        public final String output;
        @NonNull
        public final String error;

        private CommandResult(boolean successful, @NonNull String output, @NonNull String error) {
            this.successful = successful;
            this.output = output;
            this.error = error;
        }
    }

    private PrivilegeUtils() {
    }
}
