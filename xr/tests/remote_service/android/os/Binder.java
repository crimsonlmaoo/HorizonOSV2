package android.os;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;

/** Local Binder with the error handling of a remote call: exceptions travel in the reply. */
public class Binder implements IBinder {
    public static int callingUid;

    private final List<DeathRecipient> recipients = new ArrayList<>();
    private String descriptor;
    private boolean dead;

    public void attachInterface(IInterface owner, String descriptor) {
        this.descriptor = descriptor;
    }

    @Override
    public String getInterfaceDescriptor() {
        return descriptor;
    }

    public static int getCallingUid() {
        return callingUid;
    }

    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        return false;
    }

    protected void dump(FileDescriptor fd, PrintWriter out, String[] args) {
    }

    @Override
    public final boolean transact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        if (dead) throw new RemoteException("dead");
        boolean oneway = (flags & FLAG_ONEWAY) != 0;
        if (!oneway && reply == null) throw new AssertionError("two-way call without a reply");
        try {
            return onTransact(code, data, oneway ? null : reply, flags);
        } catch (RemoteException | RuntimeException e) {
            if (!oneway) {
                reply.clear();
                reply.writeException(e);
            }
            return true;
        }
    }

    @Override
    public void linkToDeath(DeathRecipient recipient, int flags) throws RemoteException {
        if (dead) throw new RemoteException("dead");
        recipients.add(recipient);
    }

    @Override
    public boolean unlinkToDeath(DeathRecipient recipient, int flags) {
        return recipients.remove(recipient);
    }

    public void die() {
        dead = true;
        for (DeathRecipient recipient : new ArrayList<>(recipients)) recipient.binderDied();
    }
}
