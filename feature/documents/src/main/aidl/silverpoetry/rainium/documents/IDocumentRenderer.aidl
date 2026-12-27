package silverpoetry.rainium.documents;

import android.os.ParcelFileDescriptor;
import android.os.SharedMemory;

// This interface cannot receive a URL, a filesystem path or a second document.
interface IDocumentRenderer {
    int open(in ParcelFileDescriptor document, boolean pdf);
    long dimensions(int pageIndex);
    boolean draw(int pageIndex, int width, int height, in SharedMemory pixels);
}
