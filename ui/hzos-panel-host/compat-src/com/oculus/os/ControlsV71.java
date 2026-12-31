package com.oculus.os;

import android.os.Binder;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.util.Log;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * HZOS replacement for v71's com.oculus.os.Controllers inside a hosted panel APK.
 *
 * <p>The original lives in the com.oculus.os.platform library, looks up OVRRemoteService and sends v71 call numbers.
 * With the v2.10 service under that name, those land on other methods. This class has the members the panels use and
 * talks only to the HZOS bridge (xr/java/RemoteServiceCompat.java). It has no code to pair, unpair or update.
 *
 * <p>patch_remote_client.py points the panel's dex at this class. The name has the length and the sort position of
 * the original, which is what makes that an in-place edit.
 */
public final class ControlsV71 {
    static final String SERVICE_NAME = "hzos.remoteservice.v71";

    private static final String TAG = "ControlsV71";
    private static final String DESCRIPTOR = "oculus.internal.remote.IRemoteService";
    private static final String CALLBACK_DESCRIPTOR = "oculus.internal.remote.IRemoteServiceStatusCallback";
    private static final int GET_ALL_SUPPORTED_DEVICE_TYPES = 3;
    private static final int GET_PAIRED_DEVICE_STATUS = 5;
    private static final int REGISTER_STATUS_CALLBACK = 18;
    private static final int ON_STATUS = 1;
    private static final int MAX_DEVICE_TYPE = 2;
    private static final long RETRY_MS = 2000;

    public enum ControllerStatus {
        CONNECTED, DISABLED, SEARCHING, UPDATING, BLOCKED_BATTERY_CHARGING, BLOCKED_BATTERY_DEAD,
        BLOCKED_UPDATE_FAILED, BLOCKED_UPDATE_REQUIRED, UNKNOWN_ERROR, CONNECTING
    }

    public enum ControllerModel {
        ERROR, UNAVAILABLE, UNKNOWN, CONTROLLER_LCON, CONTROLLER_JEDI, CONTROLLER_STARLET, STYLUS_PROTO,
        CONTROLLER_PACIFIC, CONTROLLER_RUBY, CONTROLLER_RAVEN
    }

    public enum TrackingStatus { ERROR, UNAVAILABLE, NONE, ORIENTATION, POSITION }

    public static class ControllerInfo {
        public final ControllerStatus status;
        public final ControllerModel model;
        public final String fwVersion;

        public ControllerInfo(ControllerStatus status, ControllerModel model, String fwVersion) {
            this.status = status;
            this.model = model;
            this.fwVersion = fwVersion;
        }
    }

    public interface ControllerStatusObserver {
        void updateControllerStatus(int deviceType, ControllerInfo info);
    }

    public enum ThumbstickCalibrationResult {
        SUCCESS, ALREADY_IN_PROGRESS, CONTROLLER_NOT_CONNECTED, CANCELED, INTERNAL_ERROR, UNKNOWN_ERROR
    }

    public static class ThumbstickAdcRange {
        public int minX;
        public int maxX;
        public int minY;
        public int maxY;

        public ThumbstickAdcRange(int minX, int maxX, int minY, int maxY) {
            this.minX = minX;
            this.maxX = maxX;
            this.minY = minY;
            this.maxY = maxY;
        }
    }

    public static class ThumbstickAdcCalibrationResult {
        public ThumbstickCalibrationResult operationResult;
        public ThumbstickAdcRange range;
    }

    public static class ThumbstickUpAngleCalibrationResult {
        public ThumbstickCalibrationResult operationResult;
        public float upAngle;
    }

    private final ControllerStatusObserver observer;
    private final Map<Integer, Entry> cache = new HashMap<>();
    private final StatusCallback callback = new StatusCallback();
    private final Handler worker;
    private final Runnable connect = new Runnable() {
        @Override
        public void run() {
            connect();
        }
    };
    private final Runnable disconnect = new Runnable() {
        @Override
        public void run() {
            disconnect();
        }
    };
    private final IBinder.DeathRecipient death = new IBinder.DeathRecipient() {
        @Override
        public void binderDied() {
            worker.post(disconnect);
        }
    };
    private volatile IBinder service;

    /** Thumbstick calibration only, which needs no service here. */
    public ControlsV71() {
        observer = null;
        worker = null;
    }

    public ControlsV71(ControllerStatusObserver observer) {
        this.observer = observer;
        HandlerThread thread = new HandlerThread(TAG);
        thread.start();
        worker = new Handler(thread.getLooper());
        worker.post(connect);
    }

    /** Battery percentage, or -1 when the controller or the service is not there. */
    public int getBatteryLevel(int deviceType) {
        IBinder remote = service;
        if (remote == null) return -1;
        try {
            Entry entry = queryStatus(remote, deviceType);
            return entry == null ? -1 : entry.battery;
        } catch (RemoteException | RuntimeException e) {
            Log.e(TAG, "battery level not available: " + e);
            return -1;
        }
    }

    public TrackingStatus getTrackingStatus(int deviceType) {
        if (deviceType < 0 || deviceType > MAX_DEVICE_TYPE) return TrackingStatus.ERROR;
        synchronized (cache) {
            Entry entry = cache.get(deviceType);
            return entry == null ? TrackingStatus.UNAVAILABLE : entry.tracking;
        }
    }

    // v71 sends these to the InputSettings service, which this system does not have. The results are the ones
    // Controllers returns in that case.

    public boolean resetThumbstickDeadzone(int deviceType) {
        return false;
    }

    public boolean resetThumbstickMaxAdcRangeCalibration(int deviceType) {
        return false;
    }

    public boolean applyThumbstickDeadzone(int deviceType, float deadzone) {
        return false;
    }

    public boolean applyThumbstickMaxAdcRangeCalibration(int deviceType, ThumbstickAdcRange range) {
        return false;
    }

    public ThumbstickAdcCalibrationResult calibrateThumbstickMaxAdcRange(int deviceType, int timeoutMs) {
        return null;
    }

    public ThumbstickUpAngleCalibrationResult calibrateThumbstickUpAngle(int deviceType, int timeoutMs) {
        return null;
    }

    public Float getThumbstickDeadzone(int deviceType) {
        return null;
    }

    public ThumbstickAdcRange getThumbstickMaxAdcRangeCalibration(int deviceType) {
        return null;
    }

    public void cancelCalibrationInProgress() {
    }

    private void connect() {
        IBinder remote = null;
        try {
            Method getService = Class.forName("android.os.ServiceManager").getMethod("getService", String.class);
            remote = (IBinder) getService.invoke(null, SERVICE_NAME);
            if (remote != null) {
                remote.linkToDeath(death, 0);
                registerCallback(remote);
                service = remote;
                for (int type : supportedTypes(remote)) update(type, queryStatus(remote, type));
                return;
            }
        } catch (RemoteException | ReflectiveOperationException | RuntimeException e) {
            Log.e(TAG, "cannot use " + SERVICE_NAME + ": " + e);
            service = null;
        }
        worker.postDelayed(connect, RETRY_MS);
    }

    private void disconnect() {
        if (service == null) return; // connect() failed half way and is already retrying.
        service = null;
        for (int type = 0; type <= MAX_DEVICE_TYPE; type++) {
            boolean known;
            synchronized (cache) {
                known = cache.containsKey(type);
            }
            if (known) update(type, null);
        }
        worker.postDelayed(connect, RETRY_MS);
    }

    private void registerCallback(IBinder remote) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeStrongBinder(callback);
            call(remote, REGISTER_STATUS_CALLBACK, data, reply);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static int[] supportedTypes(IBinder remote) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            call(remote, GET_ALL_SUPPORTED_DEVICE_TYPES, data, reply);
            int[] types = reply.createIntArray();
            return types == null ? new int[0] : types;
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static Entry queryStatus(IBinder remote, int deviceType) throws RemoteException {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            data.writeInterfaceToken(DESCRIPTOR);
            data.writeInt(deviceType);
            call(remote, GET_PAIRED_DEVICE_STATUS, data, reply);
            return Entry.read(reply);
        } finally {
            reply.recycle();
            data.recycle();
        }
    }

    private static void call(IBinder remote, int code, Parcel data, Parcel reply) throws RemoteException {
        if (!remote.transact(code, data, reply, 0)) throw new RemoteException("unknown call " + code);
        reply.readException();
    }

    private void update(int deviceType, Entry entry) {
        Entry old;
        synchronized (cache) {
            old = entry == null ? cache.remove(deviceType) : cache.put(deviceType, entry);
        }
        TrackingStatus tracking = entry == null ? TrackingStatus.UNAVAILABLE : entry.tracking;
        ControllerStatus status = entry == null ? null : entry.status;
        if (old != null && old.status == status && old.tracking == tracking) return;
        observer.updateControllerStatus(deviceType, entry == null
                ? new ControllerInfo(null, ControllerModel.UNAVAILABLE, "")
                : new ControllerInfo(status, entry.model, entry.fwVersion));
    }

    private final class StatusCallback extends Binder {
        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code != ON_STATUS) return super.onTransact(code, data, reply, flags);
            data.enforceInterface(CALLBACK_DESCRIPTOR);
            final int deviceType = data.readInt();
            final Entry entry = Entry.read(data);
            // The first controller is what the panels take an unknown type for.
            if (deviceType < 0 || deviceType > MAX_DEVICE_TYPE) return true;
            worker.post(new Runnable() {
                @Override
                public void run() {
                    update(deviceType, entry);
                }
            });
            return true;
        }
    }

    /** The parts of a v71 RemoteStatus the panels use. */
    private static final class Entry {
        // RemoteStatus.Status and RemoteStatus.Error ordinals.
        private static final int DISABLED = 0;
        private static final int SEARCHING = 1;
        private static final int UPDATING = 2;
        private static final int CONNECTED_ACTIVE = 3;
        private static final int CONNECTED_INACTIVE = 4;
        private static final int BLOCKED = 5;
        private static final int CONNECTING = 6;
        private static final int BATTERY_CHARGING = 0;
        private static final int BATTERY_DEAD = 1;
        private static final int UPDATE_REQUIRED = 2;
        private static final int UPDATE_FAILED = 3;
        /** RemoteStatus.Model ordinals. COULEE (7) has no counterpart in v71 Controllers either. */
        private static final ControllerModel[] MODELS = {
            ControllerModel.CONTROLLER_LCON, ControllerModel.CONTROLLER_JEDI, ControllerModel.CONTROLLER_STARLET,
            ControllerModel.STYLUS_PROTO, ControllerModel.CONTROLLER_PACIFIC, ControllerModel.CONTROLLER_RUBY,
            ControllerModel.CONTROLLER_RAVEN,
        };
        /** RemoteStatus.TrackingStatus ordinals. */
        private static final TrackingStatus[] TRACKING = {
            TrackingStatus.ERROR, TrackingStatus.NONE, TrackingStatus.ORIENTATION, TrackingStatus.POSITION,
        };

        final ControllerStatus status;
        final ControllerModel model;
        final TrackingStatus tracking;
        final String fwVersion;
        final int battery;

        private Entry(ControllerStatus status, ControllerModel model, TrackingStatus tracking, String fwVersion,
                int battery) {
            this.status = status;
            this.model = model;
            this.tracking = tracking;
            this.fwVersion = fwVersion;
            this.battery = battery;
        }

        static Entry read(Parcel in) {
            if (in.readInt() == 0) return null;
            in.readString(); // identifier
            String fwVersion = in.readString();
            in.readString(); // hardwareRev
            in.readString(); // serialNum
            in.readString(); // imuModel
            in.readDouble(); // lastConnectedTimestamp
            int battery = in.readInt();
            int state = in.readInt();
            Set<Integer> errors = new HashSet<>();
            for (int i = in.readInt(); i > 0; i--) errors.add(in.readInt());
            int model = in.readInt();
            int tracking = in.readInt();
            in.readInt(); // brightness
            return new Entry(status(state, errors),
                    model >= 0 && model < MODELS.length ? MODELS[model] : ControllerModel.UNKNOWN,
                    tracking >= 0 && tracking < TRACKING.length ? TRACKING[tracking] : TrackingStatus.UNAVAILABLE,
                    fwVersion == null ? "" : fwVersion, battery);
        }

        private static ControllerStatus status(int state, Set<Integer> errors) {
            switch (state) {
                case CONNECTED_ACTIVE:
                case CONNECTED_INACTIVE:
                    return ControllerStatus.CONNECTED;
                case DISABLED:
                    return ControllerStatus.DISABLED;
                case SEARCHING:
                    return ControllerStatus.SEARCHING;
                case UPDATING:
                    return ControllerStatus.UPDATING;
                case CONNECTING:
                    return ControllerStatus.CONNECTING;
                case BLOCKED:
                    if (errors.contains(BATTERY_CHARGING)) return ControllerStatus.BLOCKED_BATTERY_CHARGING;
                    if (errors.contains(BATTERY_DEAD)) return ControllerStatus.BLOCKED_BATTERY_DEAD;
                    if (errors.contains(UPDATE_REQUIRED) && errors.size() == 1) {
                        return ControllerStatus.BLOCKED_UPDATE_REQUIRED;
                    }
                    if (errors.contains(UPDATE_FAILED)) return ControllerStatus.BLOCKED_UPDATE_FAILED;
                    return ControllerStatus.UNKNOWN_ERROR;
                default:
                    return ControllerStatus.UNKNOWN_ERROR;
            }
        }
    }
}
