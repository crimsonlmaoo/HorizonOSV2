import android.os.Binder;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Looper;
import android.os.Parcel;
import android.os.RemoteException;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Read-only bridge between v71 panels and the v2.10 Controller Management Service (CMS).
 *
 * <p>v71 and v2.10 both call their controller interface {@code oculus.internal.remote.IRemoteService}, but number the
 * calls differently: v71 {@code setWifiRequested} (9) is v2.10 {@code unpairDevice}. {@code RemoteStatus} differs too.
 * This publishes a separate service that speaks v71, and asks CMS only for status. See docs/V71_SETTINGS_PLAN.md.
 *
 * <p>Nothing from a caller is passed through: every call to CMS is built here, and {@link #callCms} refuses any code
 * outside {@link #mayCallCms}. The process ends when CMS does, so a CMS that restarts needs a fresh bridge.
 */
public final class RemoteServiceCompat extends Binder implements IInterface {
    /** The patched v71 client (ControlsV71) knows only this name. It must never be CMS's own name. */
    static final String SERVICE_NAME = "hzos.remoteservice.v71";
    static final String CMS_SERVICE_NAME = "OVRRemoteService";
    static final String DESCRIPTOR = "oculus.internal.remote.IRemoteService";
    static final String CALLBACK_DESCRIPTOR = "oculus.internal.remote.IRemoteServiceStatusCallback";
    static final int ON_STATUS = 1;

    // The only v2.10 calls this process can make. unregisterStatusCallback (14) is left out on purpose: it is not
    // needed, and in v71 numbering it is unpairDevice.
    static final int CMS_GET_SUPPORTED_TYPES = 1;
    static final int CMS_GET_SUPPORTED_CONTROLLER_TYPES = 2;
    static final int CMS_GET_ALL_SUPPORTED_TYPES = 3;
    static final int CMS_GET_TYPE_DESCRIPTION = 4;
    static final int CMS_GET_PAIRED_STATUS = 5;
    static final int CMS_REGISTER_STATUS_CALLBACK = 13;

    /** v71 knows device types 0 to 2, and Settings shows any other type as the first controller. */
    private static final int MAX_DEVICE_TYPE = 2;
    private static final int MAX_CLIENTS = 32;
    /** v71 scanAndPairDevice result INTERNAL_ERROR. 0 would mean SUCCESS. */
    static final int PAIR_INTERNAL_ERROR = 4;
    private static final int CMS_WAIT_SECONDS = 60;

    enum Action {
        /** Ask CMS the equivalent read-only question. */
        READ,
        /** Handled in this process. CMS sees one callback, registered once. */
        LOCAL,
        /** Refused with the method's own failure value. */
        REFUSE_BOOLEAN, REFUSE_PAIRING, REFUSE_INT_ARRAY,
        /** Refused with an UnsupportedOperationException. */
        REFUSE,
        /** One-way in v71, so nobody can be told: ignored. */
        IGNORE
    }

    /** The complete v71 interface. */
    enum Call {
        GET_SUPPORTED_DEVICE_TYPES(1, "getSupportedDeviceTypes", Action.READ),
        GET_SUPPORTED_CONTROLLER_DEVICE_TYPES(2, "getSupportedControllerDeviceTypes", Action.READ),
        GET_ALL_SUPPORTED_DEVICE_TYPES(3, "getAllSupportedDeviceTypes", Action.READ),
        GET_DEVICE_TYPE_DESCRIPTION(4, "getDeviceTypeDescription", Action.READ),
        GET_PAIRED_DEVICE_STATUS(5, "getPairedDeviceStatus", Action.READ),
        SET_BUILD_FINGERPRINT(6, "setBuildFingerprint", Action.REFUSE),
        SET_OTA_REQUIRED(7, "setOtaRequired", Action.REFUSE),
        SET_OTA_FAILED(8, "setOtaFailed", Action.REFUSE),
        SET_WIFI_REQUESTED(9, "setWifiRequested", Action.REFUSE),
        SET_WIFI_ENABLED(10, "setWifiEnabled", Action.REFUSE),
        SET_WIFI_CONNECTED(11, "setWifiConnected", Action.REFUSE),
        SET_DEVICE_IS_CHARGING(12, "setDeviceIsCharging", Action.REFUSE),
        REQUEST_EXTENDED_CONNECTION(13, "requestExtendedConnection", Action.REFUSE),
        UNPAIR_DEVICE(14, "unpairDevice", Action.REFUSE_BOOLEAN),
        SCAN_AND_PAIR_DEVICE(15, "scanAndPairDevice", Action.REFUSE_PAIRING),
        SCAN_AND_PAIR_DEVICE_BY_ID(16, "scanAndPairDeviceById", Action.REFUSE_PAIRING),
        SCAN_AND_PAIR_DEVICE_FILTERED(17, "scanAndPairDeviceFiltered", Action.REFUSE_PAIRING),
        REGISTER_STATUS_CALLBACK(18, "registerStatusCallback", Action.LOCAL),
        UNREGISTER_STATUS_CALLBACK(19, "unregisterStatusCallback", Action.LOCAL),
        SET_POWERSTATE_TRANSITION_CALLBACK(20, "setPowerstateTransitionCallback", Action.REFUSE),
        DEBUG_COMMAND(21, "debugCommand", Action.REFUSE),
        VERIFY_CONTROLLERS_CONNECTABLE(22, "verifyControllersConnectable", Action.REFUSE_INT_ARRAY),
        UPDATE_DEVICE_TRACKING_STATUS(23, "updateDeviceTrackingStatus", Action.IGNORE),
        UPDATE_BRIGHTNESS_LEVEL(24, "updateBrightnessLevel", Action.IGNORE),
        GET_DEVICE_EVENT_FD(25, "getDeviceEventFd", Action.REFUSE),
        CHECK_FOR_UPDATE(26, "checkForUpdate", Action.REFUSE_BOOLEAN);

        final int code;
        final String method;
        final Action action;

        Call(int code, String method, Action action) {
            this.code = code;
            this.method = method;
            this.action = action;
        }

        static Call of(int code) {
            for (Call call : values()) {
                if (call.code == code) return call;
            }
            return null;
        }
    }

    /** Decides which uids may use the bridge. Status contains controller ids and serial numbers. */
    interface CallerPolicy {
        boolean allows(int uid);
    }

    private final IBinder cms;
    private final CallerPolicy callers;
    private final List<Client> clients = new ArrayList<>();
    private final int[] handled = new int[Call.values().length];
    private int denied;
    private int unknown;

    RemoteServiceCompat(IBinder cms, CallerPolicy callers) {
        this.cms = cms;
        this.callers = callers;
        attachInterface(this, DESCRIPTOR);
    }

    public static void main(String[] args) throws Exception {
        Method check = serviceManager("checkService", String.class);
        if (check.invoke(null, SERVICE_NAME) != null) exit(SERVICE_NAME + " is already published");
        IBinder cms = null;
        for (int i = 0; cms == null && i < CMS_WAIT_SECONDS; i++) {
            cms = (IBinder) check.invoke(null, CMS_SERVICE_NAME);
            if (cms == null) Thread.sleep(1000);
        }
        if (cms == null) exit("no " + CMS_SERVICE_NAME);
        if (!DESCRIPTOR.equals(cms.getInterfaceDescriptor())) exit(CMS_SERVICE_NAME + " has another interface");
        cms.linkToDeath(() -> exit("CMS is gone"), 0);

        RemoteServiceCompat service = new RemoteServiceCompat(cms, new HostedPanelPolicy());
        service.connect();
        serviceManager("addService", String.class, IBinder.class).invoke(null, SERVICE_NAME, service);
        log("published " + SERVICE_NAME);
        Looper.prepareMainLooper();
        Looper.loop();
    }

    /** Registers the single CMS callback that serves every v71 client. */
    void connect() throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(new StatusSink());
            callCms(CMS_REGISTER_STATUS_CALLBACK, data, reply);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    @Override
    public IBinder asBinder() {
        return this;
    }

    /** True for the v2.10 calls that only read status. Everything else is out of reach from here. */
    static boolean mayCallCms(int code) {
        switch (code) {
            case CMS_GET_SUPPORTED_TYPES:
            case CMS_GET_SUPPORTED_CONTROLLER_TYPES:
            case CMS_GET_ALL_SUPPORTED_TYPES:
            case CMS_GET_TYPE_DESCRIPTION:
            case CMS_GET_PAIRED_STATUS:
            case CMS_REGISTER_STATUS_CALLBACK:
                return true;
            default:
                return false;
        }
    }

    /** The only place that talks to CMS. */
    private void callCms(int code, Parcel data, Parcel reply) throws RemoteException {
        if (!mayCallCms(code)) throw new SecurityException("CMS call " + code + " is not allowed");
        if (!cms.transact(code, data, reply, 0)) throw new RemoteException("CMS does not know call " + code);
        reply.readException();
    }

    @Override
    protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
        // Ping, dump and the descriptor query. No interface method has a code in that range.
        if (code < FIRST_CALL_TRANSACTION || code > LAST_CALL_TRANSACTION) {
            return super.onTransact(code, data, reply, flags);
        }
        data.enforceInterface(DESCRIPTOR);
        Call call = Call.of(code);
        if (!callers.allows(getCallingUid())) {
            synchronized (this) {
                denied++;
            }
            log("denied uid " + getCallingUid() + " call " + (call == null ? code : call.method));
            throw new SecurityException("not a hosted v71 panel");
        }
        synchronized (this) {
            if (call == null) unknown++;
            else handled[call.ordinal()]++;
        }
        // Only one-way calls have no reply, and none of the v71 ones does anything here.
        if (reply == null) return true;
        if (call == null) {
            refuse(reply, "call " + code);
            return true;
        }
        switch (call.action) {
            case READ:
                read(call, data, reply);
                return true;
            case LOCAL: {
                IBinder callback = data.readStrongBinder();
                if (call == Call.REGISTER_STATUS_CALLBACK) register(callback);
                else unregister(callback);
                reply.writeNoException();
                return true;
            }
            case REFUSE_BOOLEAN:
                logRefused(call);
                reply.writeNoException();
                reply.writeInt(0);
                return true;
            case REFUSE_PAIRING:
                logRefused(call);
                reply.writeNoException();
                reply.writeInt(PAIR_INTERNAL_ERROR);
                return true;
            case REFUSE_INT_ARRAY:
                logRefused(call);
                reply.writeNoException();
                reply.writeIntArray(new int[0]);
                return true;
            case IGNORE:
                return true;
            default:
                logRefused(call);
                refuse(reply, call.method);
                return true;
        }
    }

    private static void refuse(Parcel reply, String what) {
        reply.writeException(new UnsupportedOperationException(what + " is not available to v71 panels"));
    }

    private static void logRefused(Call call) {
        log("refused " + call.method + " from uid " + getCallingUid());
    }

    /**
     * v71 clients handle only RemoteException, so a failed read is answered with "nothing there", which they show as
     * no controller. An exception would end the panel. The failure is logged here instead.
     */
    private void read(Call call, Parcel data, Parcel reply) {
        boolean takesType = call == Call.GET_PAIRED_DEVICE_STATUS || call == Call.GET_DEVICE_TYPE_DESCRIPTION;
        int type = takesType ? data.readInt() : 0;
        Object result = null;
        if (type >= 0 && type <= MAX_DEVICE_TYPE) {
            Parcel question = Parcel.obtain();
            Parcel answer = Parcel.obtain();
            try {
                question.writeInterfaceToken(DESCRIPTOR);
                if (takesType) question.writeInt(type);
                callCms(cmsCode(call), question, answer);
                if (call == Call.GET_PAIRED_DEVICE_STATUS) result = Status.readNullable(answer);
                else if (call == Call.GET_DEVICE_TYPE_DESCRIPTION) result = answer.readString();
                else result = knownTypes(answer.createIntArray());
            } catch (RemoteException | RuntimeException e) {
                log(call.method + " failed: " + e);
            } finally {
                answer.recycle();
                question.recycle();
            }
        }
        reply.writeNoException();
        if (call == Call.GET_PAIRED_DEVICE_STATUS) Status.writeNullable((Status) result, reply);
        else if (call == Call.GET_DEVICE_TYPE_DESCRIPTION) reply.writeString((String) result);
        else reply.writeIntArray(result == null ? new int[0] : (int[]) result);
    }

    /** v2.10 code of a v71 {@link Action#READ} call. */
    static int cmsCode(Call call) {
        switch (call) {
            case GET_SUPPORTED_DEVICE_TYPES: return CMS_GET_SUPPORTED_TYPES;
            case GET_SUPPORTED_CONTROLLER_DEVICE_TYPES: return CMS_GET_SUPPORTED_CONTROLLER_TYPES;
            case GET_ALL_SUPPORTED_DEVICE_TYPES: return CMS_GET_ALL_SUPPORTED_TYPES;
            case GET_DEVICE_TYPE_DESCRIPTION: return CMS_GET_TYPE_DESCRIPTION;
            case GET_PAIRED_DEVICE_STATUS: return CMS_GET_PAIRED_STATUS;
            default: throw new IllegalArgumentException(call.method + " has no CMS equivalent");
        }
    }

    private static int[] knownTypes(int[] types) {
        return types == null ? null : Arrays.stream(types).filter(t -> t >= 0 && t <= MAX_DEVICE_TYPE).toArray();
    }

    private void register(IBinder callback) {
        if (callback == null) return;
        synchronized (clients) {
            for (Client client : clients) {
                if (client.callback.equals(callback)) return;
            }
            if (clients.size() >= MAX_CLIENTS) throw new IllegalStateException("too many status callbacks");
            Client client = new Client(callback);
            try {
                callback.linkToDeath(client, 0);
            } catch (RemoteException e) {
                return; // Already dead.
            }
            clients.add(client);
        }
    }

    private void unregister(IBinder callback) {
        synchronized (clients) {
            for (int i = clients.size() - 1; i >= 0; i--) {
                Client client = clients.get(i);
                if (!client.callback.equals(callback)) continue;
                clients.remove(i);
                client.callback.unlinkToDeath(client, 0);
            }
        }
    }

    private void broadcast(int type, Status status) {
        List<Client> targets;
        synchronized (clients) {
            targets = new ArrayList<>(clients);
        }
        for (Client client : targets) {
            Parcel data = Parcel.obtain();
            try {
                data.writeInterfaceToken(CALLBACK_DESCRIPTOR);
                data.writeInt(type);
                Status.writeNullable(status, data);
                client.callback.transact(ON_STATUS, data, null, FLAG_ONEWAY);
            } catch (RemoteException e) {
                unregister(client.callback);
            } finally {
                data.recycle();
            }
        }
    }

    /** {@code dumpsys hzos.remoteservice.v71}: what panels asked for, without controller data. */
    @Override
    protected void dump(FileDescriptor fd, PrintWriter out, String[] args) {
        int uid = getCallingUid();
        if (uid != 0 && uid != 1000 && uid != 2000) return;
        synchronized (clients) {
            out.println(SERVICE_NAME + ": " + clients.size() + " status callback(s)");
        }
        synchronized (this) {
            for (Call call : Call.values()) {
                int count = handled[call.ordinal()];
                if (count > 0) out.println("  " + call.method + " (" + call.code + ") " + call.action + " x" + count);
            }
            out.println("  denied callers x" + denied + ", unknown calls x" + unknown);
        }
    }

    private final class Client implements IBinder.DeathRecipient {
        final IBinder callback;

        Client(IBinder callback) {
            this.callback = callback;
        }

        @Override
        public void binderDied() {
            unregister(callback);
        }
    }

    /** The callback CMS gets. Panels never see CMS's binder, and CMS never sees theirs. */
    private final class StatusSink extends Binder implements IInterface {
        StatusSink() {
            attachInterface(this, CALLBACK_DESCRIPTOR);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code != ON_STATUS) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(CALLBACK_DESCRIPTOR);
            int type = data.readInt();
            if (type < 0 || type > MAX_DEVICE_TYPE) return true;
            Status status;
            try {
                status = Status.readNullable(data);
            } catch (RuntimeException e) {
                log("ignored a status update: " + e);
                return true;
            }
            broadcast(type, status);
            return true;
        }
    }

    /** RemoteStatus. v2.10 adds isAttached after the battery level and controllerType at the end. */
    static final class Status {
        // Enum sizes, the same in both versions except for Model.
        private static final int STATES = 7;
        private static final int ERRORS = 7;
        private static final int TRACKING_STATES = 4;
        private static final int BRIGHTNESS_LEVELS = 3;
        /** v2.10 Model ordinal to v71 ordinal. v2.10 inserts RUBYSE at 6 and adds five more after COULEE. */
        private static final int[] MODELS = {0, 1, 2, 3, 4, 5, -1, 6, 7, -1, -1, -1, -1, -1};

        private final String[] text = new String[5]; // identifier, firmwareVersion, hardwareRev, serialNum, imuModel
        private double lastConnected;
        private int battery;
        private int state;
        private int[] errors;
        private int model;
        private int tracking;
        private int brightness;

        /** Reads the v2.10 form. Throws if v71 could not represent it. */
        static Status readNullable(Parcel in) {
            if (in.readInt() == 0) return null;
            Status status = new Status();
            for (int i = 0; i < status.text.length; i++) status.text[i] = in.readString();
            status.lastConnected = in.readDouble();
            status.battery = in.readInt();
            in.readInt(); // isAttached
            status.state = below(in.readInt(), STATES, "status");
            status.errors = new int[below(in.readInt(), ERRORS + 1, "error count")];
            for (int i = 0; i < status.errors.length; i++) status.errors[i] = below(in.readInt(), ERRORS, "error");
            status.model = MODELS[below(in.readInt(), MODELS.length, "model")];
            if (status.model < 0) throw new IllegalArgumentException("controller model unknown to v71");
            status.tracking = below(in.readInt(), TRACKING_STATES, "tracking status");
            status.brightness = below(in.readInt(), BRIGHTNESS_LEVELS, "brightness level");
            in.readString(); // controllerType
            return status;
        }

        /** Writes the v71 form. */
        static void writeNullable(Status status, Parcel out) {
            out.writeInt(status == null ? 0 : 1);
            if (status == null) return;
            for (String value : status.text) out.writeString(value);
            out.writeDouble(status.lastConnected);
            out.writeInt(status.battery);
            out.writeInt(status.state);
            out.writeInt(status.errors.length);
            for (int error : status.errors) out.writeInt(error);
            out.writeInt(status.model);
            out.writeInt(status.tracking);
            out.writeInt(status.brightness);
        }

        private static int below(int value, int limit, String what) {
            if (value < 0 || value >= limit) throw new IllegalArgumentException("bad " + what + " " + value);
            return value;
        }
    }

    /**
     * Allows root, system and shell, and the hosted v71 panels if they are signed with HZOS Shell's key. A package
     * name alone would not do, because anyone can install a package that is missing.
     */
    private static final class HostedPanelPolicy implements CallerPolicy {
        private static final String KEY_OWNER = "org.hzos.shell";
        private static final String[] PANELS = {"com.oculus.panelapp.settings", "com.oculus.systemux"};

        private final Object packages;
        private final Method packagesForUid;
        private final Method checkSignatures;

        HostedPanelPolicy() throws Exception {
            packages = Class.forName("android.app.ActivityThread").getMethod("getPackageManager").invoke(null);
            Class<?> type = Class.forName("android.content.pm.IPackageManager");
            packagesForUid = type.getMethod("getPackagesForUid", int.class);
            checkSignatures = type.getMethod("checkSignatures", String.class, String.class, int.class);
        }

        @Override
        public boolean allows(int uid) {
            if (uid == 0 || uid == 1000 || uid == 2000) return true;
            try {
                String[] names = (String[]) packagesForUid.invoke(packages, uid);
                if (names == null) return false;
                for (String name : names) {
                    if (Arrays.asList(PANELS).contains(name)
                            && (Integer) checkSignatures.invoke(packages, name, KEY_OWNER, uid / 100000) == 0) {
                        return true;
                    }
                }
            } catch (IllegalAccessException | InvocationTargetException | RuntimeException e) {
                log("cannot check uid " + uid + ": " + e);
            }
            return false;
        }
    }

    private static Method serviceManager(String name, Class<?>... parameters) throws Exception {
        return Class.forName("android.os.ServiceManager").getMethod(name, parameters);
    }

    private static void exit(String message) {
        log(message + ", stopping");
        Runtime.getRuntime().halt(1);
    }

    private static void log(String message) {
        System.out.println("[RemoteServiceCompat] " + message);
        System.out.flush();
    }
}
