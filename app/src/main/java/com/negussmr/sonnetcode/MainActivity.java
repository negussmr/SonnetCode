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
    private BluetoothSocket socket;
    private volatile java.io.OutputStream remote;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.addJavascriptInterface(this, "Android");
        web.setBackgroundColor(0xFF041C22);
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");
    }

    @JavascriptInterface
    public void copy(String code) {
        ClipboardManager c = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        c.setPrimaryClip(ClipData.newPlainText("sketch", code));
    }

    @JavascriptInterface
    public void share(String code) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, code);
        startActivity(Intent.createChooser(i, "Share sketch"));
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
            try {
                if (socket != null) socket.close();
                socket = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(address)
                        .createRfcommSocketToServiceRecord(UUID.fromString("00001101-0000-1000-8000-00805F9B34FB"));
                socket.connect();
                remote = socket.getOutputStream();
                say("Connected");
            } catch (Exception e) {
                say("Could not connect: " + e.getMessage());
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
    public void upload(String code, int baud) {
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
                say("Compiling…");
                byte[] program = compile(code);
                say("Uploading " + program.length + " bytes…");
                flash(usb, driver, program, baud);
                say("Uploaded. Your board is running it.");
            } catch (UnknownHostException e) {
                say("No internet. Compiling needs a connection.");
            } catch (Exception e) {
                say("Failed: " + e.getMessage());
            } finally {
                busy = false;
            }
        }).start();
    }

    private void say(String text) {
        runOnUiThread(() -> web.evaluateJavascript("status(" + JSONObject.quote(text) + ")", null));
    }

    private static byte[] compile(String code) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL("https://hexi.wokwi.com/build").openConnection();
        c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type", "application/json");
        c.setConnectTimeout(15000);
        c.setReadTimeout(60000);
        c.setDoOutput(true);
        c.getOutputStream().write(new JSONObject().put("sketch", code).toString().getBytes("UTF-8"));
        if (c.getResponseCode() != 200) throw new Exception("Compile server error " + c.getResponseCode());
        JSONObject reply = new JSONObject(new Scanner(c.getInputStream(), "UTF-8").useDelimiter("\\A").next());
        byte[] image = new byte[32768];
        Arrays.fill(image, (byte) 0xFF);
        int end = 0;
        for (String line : reply.optString("hex").split("\\s+")) {
            if (!line.startsWith(":") || !line.startsWith("00", 7)) continue;
            int count = Integer.parseInt(line.substring(1, 3), 16), at = Integer.parseInt(line.substring(3, 7), 16);
            for (int i = 0; i < count; i++) image[at + i] = (byte) Integer.parseInt(line.substring(9 + i * 2, 11 + i * 2), 16);
            end = Math.max(end, at + count);
        }
        if (end == 0) throw new Exception("Compile failed:\n" + reply.optString("stderr"));
        return Arrays.copyOf(image, end);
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
            send(port, new byte[]{0x51});
        } finally {
            port.close();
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
