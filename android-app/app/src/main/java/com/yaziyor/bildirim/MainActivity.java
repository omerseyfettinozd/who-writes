package com.yaziyor.bildirim;

import android.content.Intent;
import android.provider.Settings;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // Simple programmatic layout for now
        android.widget.LinearLayout layout = new android.widget.LinearLayout(this);
        layout.setOrientation(android.widget.LinearLayout.VERTICAL);
        layout.setPadding(64, 64, 64, 64);

        android.widget.TextView title = new android.widget.TextView(this);
        title.setText("WhatsApp Yazıyor Bildirimi");
        title.setTextSize(24);
        title.setPadding(0, 0, 0, 32);

        android.widget.TextView desc = new android.widget.TextView(this);
        desc.setText("Bu uygulamanın çalışması için Erişilebilirlik izinlerine ihtiyacı vardır. Aşağıdaki butona tıklayarak ayarlara gidin ve 'Yazıyor Bildirimi' servisini aktif edin.");
        desc.setPadding(0, 0, 0, 64);

        Button settingsBtn = new Button(this);
        settingsBtn.setText("Erişilebilirlik Ayarlarını Aç");
        settingsBtn.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
            startActivity(intent);
            Toast.makeText(this, "Listeden yazıyor bildirimini bulup açın", Toast.LENGTH_LONG).show();
        });

        layout.addView(title);
        layout.addView(desc);
        layout.addView(settingsBtn);

        setContentView(layout);
    }
}
