package com.scanner.audio_graffiti;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.scanner.audio_graffiti.database.entity.VoiceMemo;
import com.scanner.audio_graffiti.firebase.FirestoreHelper;

import java.io.File;

/** Owns one acknowledged publish while the map/recorder are recreated by rotation. */
public final class VoicePublishViewModel extends ViewModel {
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

    private final MutableLiveData<State> state = new MutableLiveData<>(new State(false, false, null));
    public LiveData<State> getState() { return state; }

    public void publish(FirestoreHelper helper, File audio, VoiceMemo memo, String ownerUid) {
        if (state.getValue().busy) return;
        state.setValue(new State(true, false, null));
        helper.publishVoiceMemo(audio, memo, ownerUid).addOnCompleteListener(task -> {
            String detail = task.getException() != null ? task.getException().getLocalizedMessage() : null;
            state.setValue(new State(false, task.isSuccessful(), task.isSuccessful() ? null
                    : "Could not publish. Your draft is still available. Try again."
                    + (detail != null ? " " + detail : "")));
        });
    }

    public void clearResult() { state.setValue(new State(false, false, null)); }
}
