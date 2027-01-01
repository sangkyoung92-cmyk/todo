package com.sangkyoung.todo.companion;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
import io.capawesome.capacitorjs.plugins.firebase.authentication.FirebaseAuthenticationPlugin;
import io.capawesome.capacitorjs.plugins.firebase.firestore.FirebaseFirestorePlugin;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(FirebaseAuthenticationPlugin.class);
        registerPlugin(FirebaseFirestorePlugin.class);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            CaptureNotice.register(this);
            registerPlugin(kr.myday.privatejournal.HaruPlugin.class);
            registerPlugin(DayPlugin.class);
            registerPlugin(VaultPlugin.class);
        }
        super.onCreate(savedInstanceState);
    }
}
