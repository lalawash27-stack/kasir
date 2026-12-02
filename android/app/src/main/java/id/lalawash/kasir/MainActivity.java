package id.lalawash.kasir;

import android.os.Bundle;
import android.webkit.WebView;

import androidx.activity.OnBackPressedCallback;

import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {

    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(LwBluetoothSerialPlugin.class);
        super.onCreate(savedInstanceState);

        // Tombol Back HP: diserahkan ke aplikasi (index.html) lewat lwTombolBackHp().
        // Callback ini ditambahkan SETELAH super.onCreate, jadi dipanggil lebih dulu
        // daripada penanganan bawaan Capacitor (yang langsung menutup aplikasi).
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                tanganiBack();
            }
        });
    }

    private void tanganiBack() {
        WebView wv = (getBridge() != null) ? getBridge().getWebView() : null;
        if (wv == null) {
            finish();
            return;
        }
        // Jalankan aturan Back di aplikasi. Hasil: 'ok' = sudah ditangani (mundur satu layar,
        // tutup lembar, dst), 'keluar' = aplikasi minta ditutup, 'native' = fungsi belum siap.
        final String js = "(function(){try{window.__lwKeluar=false;"
                + "if(typeof window.lwTombolBackHp!=='function')return 'native';"
                + "window.lwTombolBackHp();"
                + "return window.__lwKeluar?'keluar':'ok';}catch(e){return 'native';}})()";
        wv.evaluateJavascript(js, value -> {
            String v = (value == null) ? "" : value.replace("\"", "");
            if ("keluar".equals(v) || "native".equals(v)) {
                finish();
            }
        });
    }
}
