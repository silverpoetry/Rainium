package silverpoetry.rainium.platform;

import android.location.LocationListener;

/** Only the online application supplies this capability after runtime permission checks. */
public interface LocationSource {
    interface Registration { void remove(); }
    Registration approximateLocation(LocationListener listener);
}
