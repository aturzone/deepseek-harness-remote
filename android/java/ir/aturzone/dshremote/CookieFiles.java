package ir.aturzone.dshremote;

import android.content.Context;
import java.io.File;

/**
 * Where the native client keeps the cookies of each server: one private file for each address, outside of every
 * backup. The files of a removed server or an old address are deleted.
 */
final class CookieFiles implements Store.RemovalHook {
    private static CookieFiles instance;

    private final File directory;

    private CookieFiles(File directory) { this.directory = directory; }

    /** Call this before the first Book is mirrored, so that no removal is missed. */
    static synchronized CookieFiles of(Context context) {
        if (instance == null) {
            instance = new CookieFiles(new File(context.getApplicationContext().getNoBackupFilesDir(), "native"));
            Store.get(context).addRemovalHook(instance);
        }
        return instance;
    }

    /** The file for one server at one address. A closed connection to an old address never writes to the new file. */
    File file(long serverId, String base) {
        directory.mkdirs();
        return new File(directory, serverId + "-" + Integer.toHexString(base.hashCode()) + ".cookies");
    }

    @Override
    public void onServerRemoved(long serverId, String base) {
        File[] files = directory.listFiles((parent, name) -> name.startsWith(serverId + "-"));
        if (files == null) return;
        for (File file : files) file.delete();
    }

    @Override
    public void onServerAddressChanged(long serverId, String oldBase, String newBase) {
        file(serverId, oldBase).delete();
    }
}
