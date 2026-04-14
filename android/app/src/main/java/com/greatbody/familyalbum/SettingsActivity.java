package com.greatbody.familyalbum;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

public class SettingsActivity extends Activity {

    private EditText serverUrlInput;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.settings_activity);

        serverUrlInput = (EditText) findViewById(R.id.server_url_input);
        Button saveButton = (Button) findViewById(R.id.save_button);

        String currentUrl = AppPreferences.getServerUrl(this);
        if (!TextUtils.isEmpty(currentUrl)) {
            serverUrlInput.setText(currentUrl);
            serverUrlInput.setSelection(currentUrl.length());
        }

        saveButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                saveAndLaunch();
            }
        });
    }

    private void saveAndLaunch() {
        String serverUrl = AppPreferences.normalizeServerUrl(serverUrlInput.getText().toString());
        if (TextUtils.isEmpty(serverUrl) ||
                (!serverUrl.startsWith("http://") && !serverUrl.startsWith("https://"))) {
            Toast.makeText(this, R.string.invalid_server_url, Toast.LENGTH_SHORT).show();
            return;
        }

        AppPreferences.setServerUrl(this, serverUrl);
        Intent intent = new Intent(this, SlideshowActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }
}
