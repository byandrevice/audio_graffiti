package com.scanner.audio_graffiti;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.google.android.gms.tasks.Task;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.scanner.audio_graffiti.database.entity.User;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;

/** Keeps one Firebase operation alive when its form is recreated by rotation. */
public class AuthViewModel extends ViewModel {
    public static final class State {
        public final boolean busy;
        public final boolean success;
        public final String error;

        State(boolean busy, boolean success, String error) {
            this.busy = busy;
            this.success = success;
            this.error = error;
        }
    }

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final MutableLiveData<State> state = new MutableLiveData<>(new State(false, false, null));
    private FirebaseUser pendingProfile;

    public LiveData<State> getState() { return state; }

    public void signIn(String email, String password) {
        if (state.getValue().busy) return;
        state.setValue(new State(true, false, null));
        auth.signInWithEmailAndPassword(email, password).addOnCompleteListener(task -> finish(task, "Login failed"));
    }

    public void register(String email, String name, String password) {
        if (state.getValue().busy) return;
        state.setValue(new State(true, false, null));
        // If profile saving failed after creation, retry that step instead of creating the account twice.
        if (pendingProfile != null && auth.getCurrentUser() != null
                && pendingProfile.getUid().equals(auth.getCurrentUser().getUid())) {
            saveProfile(pendingProfile, name);
            return;
        }
        auth.createUserWithEmailAndPassword(email, password).addOnCompleteListener(task -> {
            if (!task.isSuccessful()) {
                finish(task, "Sign up failed");
                return;
            }
            pendingProfile = task.getResult().getUser();
            saveProfile(pendingProfile, name);
        });
    }

    private void saveProfile(FirebaseUser user, String name) {
        User profile = new User(name, "", "", "", "", user.getEmail(), "", false, false,
                String.valueOf(System.currentTimeMillis()));
        new FirestoreHelper().saveUserToFirestoreWithUid(user.getUid(), profile)
                .addOnCompleteListener(task -> {
                    if (task.isSuccessful()) pendingProfile = null;
                    finish(task, "Your account was created, but the profile could not be saved. Tap Create Account to retry");
                });
    }

    private void finish(Task<?> task, String fallback) {
        String detail = task.getException() != null ? task.getException().getLocalizedMessage() : null;
        state.setValue(new State(false, task.isSuccessful(), task.isSuccessful() ? null
                : fallback + (detail != null ? ": " + detail : ". Please try again.")));
    }
}
