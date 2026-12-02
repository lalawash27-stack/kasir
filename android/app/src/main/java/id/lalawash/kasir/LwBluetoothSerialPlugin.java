package id.lalawash.kasir;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;
import android.util.Base64;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Set;
import java.util.UUID;

/**
 * LwBluetoothSerial - plugin Capacitor kustom utk sambungan printer thermal
 * Bluetooth Classic/SPP (Serial Port Profile) - INI YANG DIPAKAI HAMPIR
 * SEMUA printer thermal kasir murah di Indonesia (Zjiang, Xprinter, dst),
 * BUKAN Bluetooth Low Energy (BLE). Web Bluetooth API di browser HANYA bisa
 * bicara ke perangkat BLE, makanya versi web/PWA aplikasi ini tidak bisa
 * konek ke printer2 tsb - plugin native inilah alasan utama aplikasi ini
 * perlu dijadikan APK.
 *
 * Alur yang didukung SENGAJA disederhanakan meniru pola umum aplikasi kasir:
 * pairing printer baru dilakukan lewat menu Bluetooth bawaan Android (di
 * luar aplikasi ini, sekali saja per printer), lalu di dalam aplikasi cukup
 * pilih dari daftar "perangkat yang sudah dipasangkan" (listPaired) dan
 * connect() ke situ - TIDAK melakukan scan/discovery perangkat baru sendiri,
 * supaya tidak perlu izin lokasi (ACCESS_FINE_LOCATION) sama sekali.
 *
 * CATATAN (ditemukan dari laporan error user): walau app ini tidak pernah
 * memanggil startDiscovery()/cancelDiscovery() dari kode sendiri,
 * BluetoothSocket.connect() bawaan Android TERNYATA memanggil
 * cancelDiscovery() secara internal di dalam framework - dan itu tetap
 * butuh izin BLUETOOTH_SCAN runtime di Android 12+ walaupun app tidak
 * pernah scan apa pun. Makanya BLUETOOTH_SCAN diminta di sini juga
 * (alias "bluetoothConnect" sekarang mencakup 2 izin sekaligus), supaya
 * createRfcommSocketToServiceRecord()/connect() tidak gagal dgn
 * SecurityException "Need BLUETOOTH_SCAN permission".
 */
@CapacitorPlugin(
    name = "LwBluetoothSerial",
    permissions = {
        @Permission(strings = { Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN }, alias = "bluetoothConnect")
    }
)
public class LwBluetoothSerialPlugin extends Plugin {

    // UUID standar Serial Port Profile (SPP) - dipakai HAMPIR SEMUA printer
    // thermal Bluetooth Classic di pasaran (ini bukan angka acak, ini UUID
    // baku yang didefinisikan spesifikasi Bluetooth SPP itu sendiri).
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    private volatile BluetoothSocket socket;
    private volatile OutputStream outputStream;
    private volatile boolean connected = false;

    // Penulisan dikunci supaya dua cetakan tidak saling menimpa di tengah jalan.
    private final Object writeLock = new Object();
    // Printer thermal murah punya buffer kecil: data dikirim per potongan dgn
    // jeda singkat (meniru write(data, delay) di 1010Dry), bukan sekaligus.
    private static final int CHUNK_BYTES = 512;
    private static final long CHUNK_DELAY_MS = 30;

    private boolean butuhIzinRuntime() {
        // BLUETOOTH_CONNECT baru jadi "dangerous permission" (perlu diminta
        // runtime) mulai Android 12 (API 31). Di bawah itu, permission
        // BLUETOOTH biasa di manifest sudah cukup, otomatis diberikan saat
        // instal.
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    @PluginMethod
    public void listPaired(PluginCall call) {
        if (butuhIzinRuntime() && getPermissionState("bluetoothConnect") != com.getcapacitor.PermissionState.GRANTED) {
            requestPermissionForAlias("bluetoothConnect", call, "listPairedCallback");
            return;
        }
        doListPaired(call);
    }

    @PermissionCallback
    private void listPairedCallback(PluginCall call) {
        if (getPermissionState("bluetoothConnect") == com.getcapacitor.PermissionState.GRANTED) {
            doListPaired(call);
        } else {
            call.reject("Izin Bluetooth tidak diberikan");
        }
    }

    private void doListPaired(PluginCall call) {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) {
                call.reject("Perangkat ini tidak mendukung Bluetooth");
                return;
            }
            if (!adapter.isEnabled()) {
                call.reject("BLUETOOTH_OFF");
                return;
            }
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            JSArray arr = new JSArray();
            for (BluetoothDevice d : bonded) {
                JSObject o = new JSObject();
                o.put("name", d.getName() != null ? d.getName() : d.getAddress());
                o.put("address", d.getAddress());
                arr.put(o);
            }
            JSObject ret = new JSObject();
            ret.put("devices", arr);
            call.resolve(ret);
        } catch (SecurityException se) {
            call.reject("Izin Bluetooth tidak diberikan: " + se.getMessage());
        }
    }

    @PluginMethod
    public void connect(PluginCall call) {
        if (butuhIzinRuntime() && getPermissionState("bluetoothConnect") != com.getcapacitor.PermissionState.GRANTED) {
            requestPermissionForAlias("bluetoothConnect", call, "connectCallback");
            return;
        }
        doConnect(call);
    }

    @PermissionCallback
    private void connectCallback(PluginCall call) {
        if (getPermissionState("bluetoothConnect") == com.getcapacitor.PermissionState.GRANTED) {
            doConnect(call);
        } else {
            call.reject("Izin Bluetooth tidak diberikan");
        }
    }

    // 3 cara membuka socket RFCOMM, dicoba berurutan: standar (aman), tanpa
    // pairing-secure (insecure), lalu reflection channel 1 (trik kompatibilitas).
    private BluetoothSocket bukaSocket(BluetoothDevice device, int mode) throws Exception {
        if (mode == 0) return device.createRfcommSocketToServiceRecord(SPP_UUID);
        if (mode == 1) return device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
        java.lang.reflect.Method m = device.getClass().getMethod("createRfcommSocket", int.class);
        return (BluetoothSocket) m.invoke(device, 1);
    }

    private void doConnect(PluginCall call) {
        String address = call.getString("address");
        if (address == null || address.isEmpty()) {
            call.reject("address kosong");
            return;
        }
        // Jalankan di thread terpisah - koneksi socket Bluetooth itu operasi
        // blocking (bisa makan waktu beberapa detik), tidak boleh di main thread.
        new Thread(() -> {
            try {
                closeQuietly();
                BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
                if (adapter == null) {
                    call.reject("Perangkat ini tidak mendukung Bluetooth");
                    return;
                }
                // SAMA seperti 1010Dry: hentikan pencarian Bluetooth yg mungkin
                // sedang berjalan SEBELUM connect() - koneksi SPP sering gagal
                // atau lambat kalau discovery masih aktif.
                try { adapter.cancelDiscovery(); } catch (SecurityException ignored) {}
                BluetoothDevice device = adapter.getRemoteDevice(address);
                BluetoothSocket sock = null;
                String lastErr = null;
                // Sampai 2 putaran x 3 mode socket; jeda sebentar antar putaran
                // supaya printer sempat melepas koneksi sebelumnya.
                for (int putaran = 0; putaran < 2 && sock == null; putaran++) {
                    for (int mode = 0; mode < 3 && sock == null; mode++) {
                        BluetoothSocket s = null;
                        try {
                            s = bukaSocket(device, mode);
                            s.connect();
                            sock = s;
                        } catch (SecurityException se) {
                            call.reject("Izin Bluetooth tidak diberikan: " + se.getMessage());
                            return;
                        } catch (Exception e) {
                            lastErr = e.getMessage();
                            if (s != null) { try { s.close(); } catch (Exception ignored) {} }
                        }
                    }
                    if (sock == null && putaran == 0) {
                        try { Thread.sleep(700); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
                    }
                }
                if (sock == null) {
                    call.reject("Gagal konek ke printer: " + (lastErr != null ? lastErr : "tidak ada respons dari printer"));
                    return;
                }
                socket = sock;
                outputStream = sock.getOutputStream();
                connected = true;
                mulaiPembaca(sock);
                JSObject ret = new JSObject();
                ret.put("connected", true);
                ret.put("name", device.getName() != null ? device.getName() : address);
                call.resolve(ret);
            } catch (SecurityException se) {
                call.reject("Izin Bluetooth tidak diberikan: " + se.getMessage());
            } catch (Exception e) {
                call.reject("Gagal konek ke printer: " + e.getMessage());
            }
        }).start();
    }

    // Thread pembaca (seperti ConnectedThread di 1010Dry): terus membaca socket
    // supaya putusnya sambungan (printer mati/menjauh) langsung ketahuan, dan
    // aplikasi diberi tahu lewat event "printerDisconnected".
    private void mulaiPembaca(final BluetoothSocket sock) {
        Thread t = new Thread(() -> {
            byte[] buf = new byte[1024];
            String alasan = "printer menutup sambungan (EOF)";
            try {
                InputStream in = sock.getInputStream();
                while (in.read(buf) >= 0) { /* balasan printer diabaikan */ }
            } catch (Exception e) {
                alasan = "baca gagal: " + e.getMessage();
            }
            putusTakSengaja(sock, alasan);
        });
        t.setDaemon(true);
        t.start();
    }

    // Dipanggil saat sambungan putus TANPA diminta aplikasi.
    private void putusTakSengaja(BluetoothSocket sock, String alasan) {
        if (socket != sock) return; // putus karena disconnect() sengaja - abaikan
        closeQuietly();
        JSObject ev = new JSObject();
        ev.put("reason", alasan == null ? "tidak diketahui" : alasan);
        notifyListeners("printerDisconnected", ev);
    }

    @PluginMethod
    public void write(PluginCall call) {
        String base64Data = call.getString("data");
        if (base64Data == null) {
            call.reject("data kosong");
            return;
        }
        if (outputStream == null || !connected) {
            call.reject("Printer belum tersambung");
            return;
        }
        final int chunk = Math.max(64, call.getInt("chunk", CHUNK_BYTES));
        final long delay = Math.max(0, call.getInt("delay", (int) CHUNK_DELAY_MS));
        new Thread(() -> {
            final BluetoothSocket sockSaatIni = socket;
            try {
                byte[] bytes = Base64.decode(base64Data, Base64.NO_WRAP);
                synchronized (writeLock) {
                    OutputStream out = outputStream;
                    if (out == null || !connected) throw new IOException("Printer belum tersambung");
                    for (int i = 0; i < bytes.length; i += chunk) {
                        int n = Math.min(chunk, bytes.length - i);
                        out.write(bytes, i, n);
                        out.flush();
                        if (i + n < bytes.length && delay > 0) Thread.sleep(delay);
                    }
                }
                call.resolve();
            } catch (IOException e) {
                // Gagal menulis = sambungan sudah putus: bersihkan & kabari aplikasi.
                if (sockSaatIni != null) putusTakSengaja(sockSaatIni, "gagal kirim: " + e.getMessage());
                call.reject("Gagal kirim data ke printer: " + e.getMessage());
            } catch (Exception e) {
                call.reject("Gagal kirim data ke printer: " + e.getMessage());
            }
        }).start();
    }

    @PluginMethod
    public void isConnected(PluginCall call) {
        JSObject ret = new JSObject();
        BluetoothSocket sk = socket;
        ret.put("connected", connected && sk != null && sk.isConnected());
        call.resolve(ret);
    }

    @PluginMethod
    public void disconnect(PluginCall call) {
        closeQuietly();
        call.resolve();
    }

    /**
     * Cek apakah Bluetooth di HP sedang menyala. Dipakai layar penghadang
     * Bluetooth di index.html: kalau mati (atau HP tidak punya Bluetooth),
     * aplikasi tidak bisa dilanjutkan. Hanya membaca status adapter.
     */
    @PluginMethod
    public void isBluetoothOn(PluginCall call) {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            JSObject ret = new JSObject();
            ret.put("ada", adapter != null);
            ret.put("nyala", adapter != null && adapter.isEnabled());
            call.resolve(ret);
        } catch (SecurityException se) {
            call.reject("Izin Bluetooth tidak diberikan: " + se.getMessage());
        }
    }

    @PluginMethod
    public void openBluetoothSettings(PluginCall call) {
        // Membuka layar Pengaturan Bluetooth bawaan Android supaya kasir bisa
        // memasangkan (pairing) printer baru dari sana - aplikasi ini sengaja
        // TIDAK melakukan scan Bluetooth sendiri (lihat komentar kelas ini).
        try {
            Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
            getActivity().startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            call.reject("Tidak bisa membuka Pengaturan Bluetooth: " + e.getMessage());
        }
    }

    private void closeQuietly() {
        // socket di-null-kan DULU sebelum ditutup, supaya thread pembaca tahu
        // bahwa penutupan ini disengaja (lihat putusTakSengaja).
        BluetoothSocket s = socket;
        OutputStream o = outputStream;
        socket = null;
        outputStream = null;
        connected = false;
        try { if (o != null) o.close(); } catch (Exception ignored) {}
        try { if (s != null) s.close(); } catch (Exception ignored) {}
    }
}
