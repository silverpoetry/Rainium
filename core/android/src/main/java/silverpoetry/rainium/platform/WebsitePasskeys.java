package silverpoetry.rainium.platform;

import android.app.Activity;
import android.os.CancellationSignal;

/** Only for a browser-mediated public key request already authorized for its HTTPS origin.
 * A credential provider may decline this browser. Never retry under the app's own identity. */
public interface WebsitePasskeys {
    interface Reply {
        void success(String responseJson);
        void dismissed();
        void unavailable();
    }

    boolean available(Activity activity);
    void requestPasskey(Activity activity, boolean create, String origin, String requestJson,
                        CancellationSignal cancel, Reply reply);
}
