package com.scanner.audio_graffiti;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import com.google.firebase.auth.FirebaseAuth;

/**
 * Entry launcher Activity that routes users to the Login Screen (LoginActivity).
 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        // Firebase restores the persisted session before routing a cold launch.
        Intent intent = new Intent(MainActivity.this, FirebaseAuth.getInstance().getCurrentUser() != null
                ? CampusMapActivity.class : LoginActivity.class);
        startActivity(intent);
        finish();
    }
}
