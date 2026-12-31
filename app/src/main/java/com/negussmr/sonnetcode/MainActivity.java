package com.negussmr.sonnetcode;

import android.app.*;
import android.bluetooth.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import org.json.JSONArray;
import android.hardware.usb.*;
import com.hoho.android.usbserial.driver.*;
import java.net.*;
import java.util.*;
import org.json.JSONObject;
import android.content.*;
import android.os.Bundle;
import android.webkit.*;

public class MainActivity extends Activity {
    private WebView web;
    private volatile boolean busy;
    private ValueCallback<Uri[]> picker;
    private String pending;
    private BluetoothSocket socket;
    private volatile java.io.OutputStream remote;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(this, "Android");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (picker != null) picker.onReceiveValue(null);
                picker = callback;
                startActivityForResult(params.createIntent(), 2);
                return true;
            }
        });
        web.setBackgroundColor(0xFF041C22);
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @JavascriptInterface
    public void copy(String code) {
        try {
            ClipboardManager c = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            c.setPrimaryClip(ClipData.newPlainText("code", code));
        } catch (Exception e) {
            say("Too big to copy. Use Save file.");
        }
    }

    @JavascriptInterface
    public void share(String code) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code);
        try { startActivity(Intent.createChooser(i, "Share code")); } catch (Exception e) { say("Too big to share. Use Save file."); }
    }

    @JavascriptInterface
    public void save(String name, String text) {
        pending = text;
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(Intent.EXTRA_TITLE, name), 3);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == 2 && picker != null) {
            picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(result, data));
            picker = null;
        }
        if (request == 3 && result == RESULT_OK && data != null && pending != null) {
            try (java.io.OutputStream out = getContentResolver().openOutputStream(data.getData())) {
                out.write(pending.getBytes("UTF-8"));
                say("Saved");
            } catch (Exception e) {
                say("Could not save: " + e.getMessage());
            }
        }
    }

    @JavascriptInterface
    public String btDevices() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 31 && checkSelfPermission("android.permission.BLUETOOTH_CONNECT") != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 1));
                return "[]";
            }
            JSONArray list = new JSONArray();
            for (BluetoothDevice d : BluetoothAdapter.getDefaultAdapter().getBondedDevices())
                list.put(new JSONObject().put("n", d.getName()).put("a", d.getAddress()));
            return list.toString();
        } catch (Exception e) {
            return "[]";
        }
    }

    @JavascriptInterface
    public void btConnect(String address) {
        new Thread(() -> {
            boolean linked = false;
            try {
                if (socket != null) socket.close();
                socket = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address)
                        .createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"));
                socket.connect();
                remote = socket.getOutputStream();
                say("Connected");
                linked = true;
                java.io.InputStream in = socket.getInputStream();
                byte[] buffer = new byte[64];
                for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) {
                    String text = new String(buffer, 0, n, "UTF-8");
                    runOnUiThread(() -> web.evaluateJavascript("rx(" + JSONObject.quote(text) + ")", null));
                }
            } catch (Exception e) {
                say(linked ? "Disconnected" : "Could not connect: " + e.getMessage());
                remote = null;
            }
        }).start();
    }

    @JavascriptInterface
    public void btSend(String text) {
        try {
            if (remote != null) remote.write(text.getBytes());
        } catch (Exception e) {
            remote = null;
            say("Connection lost");
        }
    }

    @JavascriptInterface
    public void open(String url) {
        if (url.startsWith("https://")) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    @JavascriptInterface
    public void upload(String code, int baud, String files, int limit) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            try {
                UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
                List<UsbSerialDriver> found = UsbSerialProber.getDefaultProber().findAllDrivers(usb);
                if (found.isEmpty()) throw new Exception("No board found. Connect it with a USB OTG cable.");
                UsbSerialDriver driver = found.get(0);
                if (!usb.hasPermission(driver.getDevice())) {
                    usb.requestPermission(driver.getDevice(), PendingIntent.getBroadcast(this, 0,
                            new Intent("sonnetcode.USB").setPackage(getPackageName()), PendingIntent.FLAG_IMMUTABLE));
                    throw new Exception("Allow USB access, then tap Upload again.");
                }
                monitorStop();
                say("Compiling…");
                byte[] program = compile(code, files);
                say("Uploading " + program.length + " bytes…");
                if (program.length > limit) throw new Exception("Too big for this board: " + program.length + " of " + limit + " bytes.");
                flash(usb, driver, program, baud);
                say("Uploaded. Your board is running it.");
            } catch (Exception e) {
                say("Failed: " + e.getMessage());
            } finally {
                busy = false;
            }
        }).start();
    }

    @JavascriptInterface
    public void btDisconnect() {
        try {
            if (socket != null) socket.close();
        } catch (Exception ignored) { }
    }

    private volatile boolean monitoring;
    private volatile UsbSerialPort monitorPort;
    private Thread monitorThread;

    private UsbSerialDriver board(UsbManager usb) throws Exception {
        List<UsbSerialDriver> found = UsbSerialProber.getDefaultProber().findAllDrivers(usb);
        if (found.isEmpty()) throw new Exception("No board found. Connect it with a USB OTG cable.");
        UsbSerialDriver driver = found.get(0);
        if (!usb.hasPermission(driver.getDevice())) {
            usb.requestPermission(driver.getDevice(), PendingIntent.getBroadcast(this, 0,
                    new Intent("sonnetcode.USB").setPackage(getPackageName()), PendingIntent.FLAG_IMMUTABLE));
            throw new Exception("Allow USB access, then try again.");
        }
        return driver;
    }

    // Serial monitor: shows what the board prints over USB
    @JavascriptInterface
    public synchronized void monitor(int baud) {
        monitorStop();
        monitoring = true;
        monitorThread = new Thread(() -> {
            UsbSerialPort port = null;
            try {
                UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
                UsbSerialDriver driver = board(usb);
                port = driver.getPorts().get(0);
                port.open(usb.openDevice(driver.getDevice()));
                port.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
                port.setDTR(true);
                port.setRTS(true);
                monitorPort = port;
                say("Monitor open at " + baud);
                byte[] in = new byte[256];
                while (monitoring) {
                    int n = port.read(in, 200);
                    if (n <= 0) continue;
                    String text = new String(in, 0, n, "UTF-8");
                    runOnUiThread(() -> web.evaluateJavascript("serial(" + JSONObject.quote(text) + ")", null));
                }
            } catch (Exception e) {
                if (monitoring) say("Monitor: " + e.getMessage());
            } finally {
                monitorPort = null;
                try {
                    if (port != null) port.close();
                } catch (Exception ignored) { }
            }
        });
        monitorThread.start();
    }

    @JavascriptInterface
    public synchronized void monitorStop() {
        monitoring = false;
        if (monitorThread != null) {
            try {
                monitorThread.join(1500);
            } catch (InterruptedException ignored) { }
            monitorThread = null;
        }
    }

    @JavascriptInterface
    public void serialSend(String text) {
        UsbSerialPort port = monitorPort;
        if (port == null) {
            say("Press Start first.");
            return;
        }
        try {
            port.write(text.getBytes("UTF-8"), 1000);
        } catch (Exception e) {
            say("Send failed");
        }
    }

    // ESP32, offline: install the Sonnetcode firmware once, then send programs to it
    @JavascriptInterface
    public void uploadProgram(String program) {
        if (busy) return;
        busy = true;
        new Thread(() -> {
            try {
                monitorStop();
                UsbManager usb = (UsbManager) getSystemService(USB_SERVICE);
                UsbSerialDriver driver = board(usb);
                byte[] code = android.util.Base64.decode(program, android.util.Base64.DEFAULT);
                say("Uploading");
                if (!deliver(usb, driver, code, true)) {
                    if (!confirm("This ESP32 is not running SonnetCode yet. Installing it replaces the firmware on the board.")) throw new Exception("Nothing was changed.");
                    say("First time on this ESP32: installing SonnetCode, about 2 minutes.");
                    install(usb, driver);
                    if (!deliver(usb, driver, code, true)) throw new Exception("The ESP32 did not answer.");
                }
                say("Uploaded. Your ESP32 is running it.");
            } catch (Exception e) {
                say("Failed: " + e.getMessage());
            } finally {
                busy = false;
            }
        }).start();
    }

    private void install(UsbManager usb, UsbSerialDriver driver) throws Exception {
        byte[] image;
        try (java.io.InputStream in = getAssets().open("fw-esp32.bin")) {
            image = drain(in);
        } catch (java.io.IOException e) {
            throw new Exception("This APK was built without the ESP32 firmware.");
        }
        UsbSerialPort port = driver.getPorts().get(0);
        port.open(usb.openDevice(driver.getDevice()));
        try {
            flashEsp(port, image);
        } finally {
            port.close();
        }
    }

    // Restarts the board, waits for Sonnetcode to say SC1, then sends the program
    private static boolean deliver(UsbManager usb, UsbSerialDriver driver, byte[] code, boolean esp) throws Exception {
        UsbSerialPort port = driver.getPorts().get(0);
        port.open(usb.openDevice(driver.getDevice()));
        try {
            port.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
            port.setDTR(false);
            port.setRTS(esp);
            Thread.sleep(100);
            if (esp) {
                port.setRTS(false);
            } else {
                port.setDTR(true);
                port.setRTS(true);
            }
            if (!await(port, "SC1", 4000)) return false;
            byte[] packet = new byte[code.length + 5];
            packet[0] = 0x7E;
            packet[1] = 'S';
            packet[2] = 'C';
            packet[3] = (byte) code.length;
            packet[4] = (byte) (code.length >> 8);
            System.arraycopy(code, 0, packet, 5, code.length);
            port.write(packet, 5000);
            if (!await(port, "OK", 8000)) throw new Exception("The board did not save the program.");
            return true;
        } finally {
            port.close();
        }
    }

    private static boolean await(UsbSerialPort port, String word, int ms) throws Exception {
        StringBuilder seen = new StringBuilder();
        byte[] in = new byte[64];
        long until = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < until) {
            int n = port.read(in, 100);
            if (n > 0) seen.append(new String(in, 0, n, "ISO-8859-1"));
            if (seen.indexOf(word) >= 0) return true;
        }
        return false;
    }

    private static byte[] words(int... values) {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(values.length * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int v : values) b.putInt(v);
        return b.array();
    }

    // The ESP32 ROM bootloader protocol (SLIP frames), as used by esptool
    private void flashEsp(UsbSerialPort port, byte[] image) throws Exception {
        port.setParameters(115200, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
        port.setDTR(false);
        port.setRTS(true);
        Thread.sleep(100);
        port.setDTR(true);
        port.setRTS(false);
        Thread.sleep(50);
        port.setDTR(false);
        byte[] sync = new byte[36];
        Arrays.fill(sync, (byte) 0x55);
        sync[0] = 7;
        sync[1] = 7;
        sync[2] = 0x12;
        sync[3] = 0x20;
        boolean synced = false;
        for (int i = 0; i < 10 && !synced; i++) {
            try {
                command(port, 0x08, sync, 0, 300);
                synced = true;
            } catch (Exception retry) { }
        }
        if (!synced) throw new Exception("ESP32 not responding. Hold BOOT and try again.");
        byte[] junk = new byte[256];
        while (port.read(junk, 100) > 0) { }
        command(port, 0x0D, new byte[8], 0, 3000);
        int size = image.length;
        while (size > 0 && image[size - 1] == (byte) 0xFF) size--;
        int block = 1024, blocks = (size + block - 1) / block;
        say("Erasing flash");
        command(port, 0x02, words(blocks * block, blocks, block, 0), 0, 60000);
        for (int i = 0; i < blocks; i++) {
            byte[] packet = new byte[16 + block];
            Arrays.fill(packet, (byte) 0xFF);
            System.arraycopy(words(block, i, 0, 0), 0, packet, 0, 16);
            System.arraycopy(image, i * block, packet, 16, Math.min(block, image.length - i * block));
            int sum = 0xEF;
            for (int k = 16; k < packet.length; k++) sum ^= packet[k] & 0xFF;
            command(port, 0x03, packet, sum, 5000);
            if (i % 32 == 0) say("Writing " + (i * 100 / blocks) + "%");
        }
        port.setRTS(true);
        Thread.sleep(100);
        port.setRTS(false);
    }

    private static void command(UsbSerialPort port, int op, byte[] data, int sum, int timeout) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] head = {0, (byte) op, (byte) data.length, (byte) (data.length >> 8), (byte) sum, 0, 0, 0};
        out.write(0xC0);
        for (byte[] part : new byte[][]{head, data})
            for (byte b : part) {
                if (b == (byte) 0xC0) { out.write(0xDB); out.write(0xDC); }
                else if (b == (byte) 0xDB) { out.write(0xDB); out.write(0xDD); }
                else out.write(b);
            }
        out.write(0xC0);
        port.write(out.toByteArray(), 3000);
        java.io.ByteArrayOutputStream frame = new java.io.ByteArrayOutputStream();
        boolean escaped = false;
        byte[] in = new byte[256];
        long until = System.currentTimeMillis() + timeout;
        while (System.currentTimeMillis() < until) {
            int n = port.read(in, 100);
            for (int i = 0; i < n; i++) {
                int b = in[i] & 0xFF;
                if (b == 0xC0) {
                    byte[] reply = frame.toByteArray();
                    frame.reset();
                    if (reply.length > 8 && reply[0] == 1 && (reply[1] & 0xFF) == op) {
                        if (reply[8] != 0) throw new Exception("ESP32 refused step " + op);
                        return;
                    }
                } else if (escaped) {
                    frame.write(b == 0xDC ? 0xC0 : 0xDB);
                    escaped = false;
                } else if (b == 0xDB) escaped = true;
                else frame.write(b);
            }
        }
        throw new Exception("ESP32 stopped answering");
    }

    private void say(String text) {
        runOnUiThread(() -> web.evaluateJavascript("status(" + JSONObject.quote(text) + ")", null));
    }

    // Compiles on the phone with the AVR compiler packed into the app (tools/toolchain.sh)
    private byte[] compile(String code, String files) throws Exception {
        java.io.File tools = unpackTools(), work = new java.io.File(getCacheDir(), "build");
        remove(work);
        work.mkdirs();
        try (java.io.OutputStream out = new java.io.FileOutputStream(new java.io.File(work, "sketch.cpp"))) {
            out.write(("#include <Arduino.h>\n" + code).getBytes("UTF-8"));
        }
        List<String> units = new ArrayList<>();
        units.add("sketch");
        JSONObject lib = new JSONObject(files);
        for (Iterator<String> it = lib.keys(); it.hasNext(); ) {
            String name = it.next();
            if (name.contains("..")) continue;
            java.io.File file = new java.io.File(work, name);
            file.getParentFile().mkdirs();
            try (java.io.OutputStream out = new java.io.FileOutputStream(file)) {
                out.write(lib.getString(name).getBytes("UTF-8"));
            }
            if (name.endsWith(".cpp")) units.add(name.substring(0, name.length() - 4));
        }
        for (String unit : units) {
            run(tools, work, "cc1plus", unit, units);
            run(tools, work, "as", unit, units);
        }
        run(tools, work, "ld", "sketch", units);
        run(tools, work, "objcopy", "sketch", units);
        byte[] program = read(new java.io.File(work, "sketch.bin"));
        if (program.length > 32256) throw new Exception("Program too big for this board.");
        return program;
    }

    private void run(java.io.File tools, java.io.File work, String tool, String unit, List<String> units) throws Exception {
            List<String> line = new ArrayList<>();
            line.add(getApplicationInfo().nativeLibraryDir + "/libmusl.so");
            line.add("--library-path");
            line.add(new java.io.File(tools, "lib").getPath());
            line.add(new java.io.File(tools, "bin/" + tool).getPath());
            for (String arg : new String(read(new java.io.File(tools, tool + ".args")), "UTF-8").split("\n"))
                {
                String a = arg.replace("@T@", tools.getPath());
                for (String end : new String[]{".cpp", ".s", ".o"})
                    if (a.equals("@W@/sketch" + end)) a = "@W@/" + unit + end;
                line.add(a.replace("@W@", work.getPath()));
                if (tool.equals("ld") && arg.equals("@W@/sketch.o"))
                    for (String extra : units.subList(1, units.size())) line.add(work.getPath() + "/" + extra + ".o");
            }
            Process process = new ProcessBuilder(line).redirectErrorStream(true).start();
            String log = new String(drain(process.getInputStream()), "UTF-8").replace(work.getPath() + "/", "");
            if (process.waitFor() != 0)
                throw new Exception("Compile failed:\n" + log.substring(0, Math.min(600, log.length())));
    }

    // Unpacks the compiler the first time, and again after an app update
    private java.io.File unpackTools() throws Exception {
        java.io.File tools = new java.io.File(getFilesDir(), "tc"), stamp = new java.io.File(tools, "stamp");
        String version = String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime);
        if (stamp.exists() && new String(read(stamp), "UTF-8").equals(version)) return tools;
        say("Setting up the compiler (first time only)…");
        remove(tools);
        String abi = android.os.Process.is64Bit() ? "arm64-v8a" : "armeabi-v7a";
        try (java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(getAssets().open("tc-" + abi + ".zip"))) {
            for (java.util.zip.ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                if (entry.isDirectory()) continue;
                java.io.File file = new java.io.File(tools, entry.getName());
                file.getParentFile().mkdirs();
                try (java.io.OutputStream out = new java.io.FileOutputStream(file)) {
                    byte[] buffer = new byte[8192];
                    for (int n = zip.read(buffer); n >= 0; n = zip.read(buffer)) out.write(buffer, 0, n);
                }
            }
        }
        try (java.io.OutputStream out = new java.io.FileOutputStream(stamp)) {
            out.write(version.getBytes("UTF-8"));
        }
        return tools;
    }

    private static byte[] drain(java.io.InputStream in) throws Exception {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int n = in.read(buffer); n >= 0; n = in.read(buffer)) out.write(buffer, 0, n);
        return out.toByteArray();
    }

    private static byte[] read(java.io.File file) throws Exception {
        try (java.io.InputStream in = new java.io.FileInputStream(file)) {
            return drain(in);
        }
    }

    private static void remove(java.io.File file) {
        java.io.File[] inside = file.listFiles();
        if (inside != null) for (java.io.File child : inside) remove(child);
        file.delete();
    }

    // STK500v1, the protocol of the Uno and Nano bootloaders
    private static void flash(UsbManager usb, UsbSerialDriver driver, byte[] program, int baud) throws Exception {
        UsbSerialPort port = driver.getPorts().get(0);
        port.open(usb.openDevice(driver.getDevice()));
        try {
            port.setParameters(baud, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE);
            port.setDTR(false);
            port.setRTS(false);
            Thread.sleep(250);
            port.setDTR(true);
            port.setRTS(true);
            Thread.sleep(50);
            boolean synced = false;
            for (int i = 0; i < 8 && !synced; i++) {
                try {
                    port.read(new byte[64], 30);
                    send(port, new byte[]{0x30});
                    synced = true;
                } catch (Exception retry) { }
            }
            if (!synced) throw new Exception("Board not responding. Check the board type in Custom.");
            send(port, new byte[]{0x50});
            for (int at = 0; at < program.length; at += 128) {
                send(port, new byte[]{0x55, (byte) (at / 2), (byte) ((at / 2) >> 8)});
                byte[] page = new byte[132];
                Arrays.fill(page, (byte) 0xFF);
                page[0] = 0x64;
                page[1] = 0;
                page[2] = (byte) 128;
                page[3] = 'F';
                System.arraycopy(program, at, page, 4, Math.min(128, program.length - at));
                send(port, page);
            }
            for (int at = 0; at < program.length; at += 128) {
                send(port, new byte[]{0x55, (byte) (at / 2), (byte) ((at / 2) >> 8)});
                verify(port, program, at);
            }
            send(port, new byte[]{0x51});
        } finally {
            port.close();
        }
    }

    // reads a page back and compares it with what was sent
    private static void verify(UsbSerialPort port, byte[] program, int at) throws Exception {
        port.write(new byte[]{0x74, 0, (byte) 128, 'F', 0x20}, 1000);
        byte[] reply = new byte[130], in = new byte[256];
        int got = 0;
        long until = System.currentTimeMillis() + 1000;
        while (got < 130 && System.currentTimeMillis() < until) {
            int n = port.read(in, 100);
            for (int i = 0; i < n && got < 130; i++) reply[got++] = in[i];
        }
        if (got < 130) throw new Exception("Upload check got no answer. Try again.");
        for (int i = 0; i < 128 && at + i < program.length; i++)
            if (reply[i + 1] != program[at + i]) throw new Exception("Upload check failed. Try again.");
    }

    private boolean confirm(String text) throws InterruptedException {
        java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        boolean[] yes = {false};
        runOnUiThread(() -> new AlertDialog.Builder(this).setMessage(text)
                .setPositiveButton("Install", (d, w) -> yes[0] = true)
                .setNegativeButton("Cancel", null)
                .setOnDismissListener(d -> done.countDown()).show());
        done.await();
        return yes[0];
    }

    // Web preview runs in its own view, which has no access to the app's functions
    @JavascriptInterface
    public void preview(String html) {
        runOnUiThread(() -> {
            WebView page = new WebView(this);
            page.getSettings().setJavaScriptEnabled(true);
            page.setWebChromeClient(new WebChromeClient());
            page.setWebViewClient(new WebViewClient());
            page.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
            Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
            dialog.setContentView(page);
            dialog.setOnDismissListener(d -> page.destroy());
            dialog.show();
        });
    }

    // Saved work lives in a file, which has no small size limit
    @JavascriptInterface
    public String load() {
        try {
            return new String(read(new java.io.File(getFilesDir(), "state.json")), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    @JavascriptInterface
    public boolean store(String data) {
        java.io.File next = new java.io.File(getFilesDir(), "state.tmp");
        try {
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(next)) {
                out.write(data.getBytes("UTF-8"));
                out.getFD().sync();
            }
            return next.renameTo(new java.io.File(getFilesDir(), "state.json"));
        } catch (Exception e) {
            return false;
        }
    }

    @JavascriptInterface
    public String version() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "unknown";
        }
    }

    private static void send(UsbSerialPort port, byte[] command) throws Exception {
        byte[] out = Arrays.copyOf(command, command.length + 1);
        out[command.length] = 0x20;
        port.write(out, 1000);
        byte[] in = new byte[64];
        int got = 0;
        long until = System.currentTimeMillis() + 500;
        while (got < 2 && System.currentTimeMillis() < until) {
            int n = port.read(in, 100);
            for (int i = 0; i < n && got < 2; i++, got++)
                if (in[i] != (got == 0 ? 0x14 : 0x10)) throw new Exception("Upload failed: bad reply from board.");
        }
        if (got < 2) throw new Exception("Upload failed: no reply from board.");
    }

    @Override
    public void onBackPressed() {
        web.evaluateJavascript("goBack()", r -> { if (!"true".equals(r)) finish(); });
    }
}
