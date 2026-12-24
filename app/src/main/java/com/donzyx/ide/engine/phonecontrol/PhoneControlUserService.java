package com.donzyx.ide.engine.phonecontrol;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Privileged Shizuku UserService executed outside the app sandbox (shell/root UID).
 * Runs real input injections, app launches, ephemeral in-memory screenshots (screencap -p),
 * and ephemeral UI hierarchy dumps (uiautomator dump /dev/tty) with ZERO disk writes.
 */
public class PhoneControlUserService extends IPhoneControlService.Stub {

    @Override
    public int execCommand(String command) {
        if (command == null || command.trim().isEmpty()) return -1;
        try {
            Process proc = new ProcessBuilder("/system/bin/sh", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            try (InputStream is = proc.getInputStream()) {
                byte[] drain = new byte[1024];
                while (is.read(drain) != -1) {
                    // Drain stdout so process never blocks
                }
            }
            return proc.waitFor();
        } catch (Exception e) {
            return -1;
        }
    }

    @Override
    public String execCapture(String command) {
        if (command == null || command.trim().isEmpty()) return "";
        try {
            Process proc = new ProcessBuilder("/system/bin/sh", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                char[] buf = new char[4096];
                int n;
                int total = 0;
                while ((n = br.read(buf)) != -1 && total < 200_000) {
                    out.append(buf, 0, n);
                    total += n;
                }
            }
            proc.waitFor();
            return out.toString();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public byte[] captureScreenPng() {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try {
            Process proc = new ProcessBuilder("/system/bin/screencap", "-p").start();
            try (InputStream is = proc.getInputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) != -1) {
                    baos.write(buf, 0, n);
                }
            }
            proc.waitFor();
            return baos.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        } finally {
            try {
                baos.close();
            } catch (Exception ignored) {
            }
        }
    }

    @Override
    public void destroy() {
        System.exit(0);
    }
}
