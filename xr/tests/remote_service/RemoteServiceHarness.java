import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.IInterface;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.ServiceManager;

import com.oculus.os.ControlsV71;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Runs the bridge and the panel client against a fake CMS that uses the v2.10 numbering. Prints the bridge's table
 * for test_remote_service.py, or throws.
 */
public final class RemoteServiceHarness {
    private static final String DESCRIPTOR = "oculus.internal.remote.IRemoteService";
    private static final String CALLBACK = "oculus.internal.remote.IRemoteServiceStatusCallback";
    private static final Set<Integer> READ_ONLY = new TreeSet<>(Arrays.asList(1, 2, 3, 4, 5, 13));
    private static final int PANEL_UID = 10123;

    /** Answers like libremoteservice.so v2.10 and notes every call that reaches it. */
    private static final class FakeCms extends Binder implements IInterface {
        final List<Integer> calls = new ArrayList<>();
        final List<IBinder> callbacks = new ArrayList<>();
        int model = 1;
        int state = 3;
        boolean fail;

        FakeCms() {
            attachInterface(this, DESCRIPTOR);
        }

        @Override
        public IBinder asBinder() {
            return this;
        }

        void writeStatus(Parcel out) {
            out.writeInt(1);
            for (String text : new String[] {"id", "fw", "hw", "serial", "imu"}) out.writeString(text);
            out.writeDouble(12.5);
            out.writeInt(80);
            out.writeInt(1); // isAttached
            out.writeInt(state);
            out.writeInt(2);
            out.writeInt(2);
            out.writeInt(6);
            out.writeInt(model);
            out.writeInt(3);
            out.writeInt(0);
            out.writeString("jedi"); // controllerType
        }

        void push(int type, boolean present) throws RemoteException {
            for (IBinder callback : callbacks) {
                Parcel data = Parcel.obtain();
                data.writeInterfaceToken(CALLBACK);
                data.writeInt(type);
                if (present) writeStatus(data);
                else data.writeInt(0);
                callback.transact(1, data, null, FLAG_ONEWAY);
            }
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            calls.add(code);
            data.enforceInterface(DESCRIPTOR);
            if (fail) throw new SecurityException("Permission denied");
            switch (code) {
                case 1:
                case 2:
                case 3:
                    end(data);
                    reply.writeNoException();
                    reply.writeIntArray(new int[] {0, 1, 2, 3, 9});
                    return true;
                case 4: {
                    int type = data.readInt();
                    end(data);
                    reply.writeNoException();
                    reply.writeString("type " + type);
                    return true;
                }
                case 5: {
                    int type = data.readInt();
                    end(data);
                    reply.writeNoException();
                    if (type == 2) reply.writeInt(0);
                    else writeStatus(reply);
                    return true;
                }
                case 13:
                    callbacks.add(data.readStrongBinder());
                    end(data);
                    reply.writeNoException();
                    return true;
                default:
                    throw new AssertionError("CMS received v2.10 call " + code);
            }
        }

        /** v2.10 calls Parcel.enforceNoDataAvail(). */
        private static void end(Parcel data) {
            check(data.dataAvail() == 0, "left over arguments");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void same(Object expected, Object actual, String message) {
        check(expected.equals(actual), message + ": expected " + expected + ", got " + actual);
    }

    private static Parcel request(Object... arguments) {
        Parcel data = Parcel.obtain();
        data.writeInterfaceToken(DESCRIPTOR);
        for (Object argument : arguments) {
            if (argument instanceof Integer) data.writeInt((Integer) argument);
            else if (argument instanceof Long) data.writeLong((Long) argument);
            else if (argument instanceof String) data.writeString((String) argument);
            else if (argument instanceof int[]) data.writeIntArray((int[]) argument);
            else if (argument instanceof String[]) data.writeStringArray((String[]) argument);
            else data.writeStrongBinder((IBinder) argument);
        }
        return data;
    }

    private static Parcel call(IBinder service, int code, Object... arguments) throws RemoteException {
        Parcel reply = Parcel.obtain();
        check(service.transact(code, request(arguments), reply, 0), "call " + code + " was not handled");
        return reply;
    }

    private static RemoteServiceCompat bridge(FakeCms cms) throws RemoteException {
        RemoteServiceCompat bridge = new RemoteServiceCompat(cms, uid -> uid == PANEL_UID);
        bridge.connect();
        Binder.callingUid = PANEL_UID;
        return bridge;
    }

    /** Arguments as each v71 proxy writes them. */
    private static Object[] arguments(int code, IBinder callback) {
        switch (code) {
            case 1: case 2: case 3: return new Object[] {};
            case 4: case 5: case 13: case 14: case 26: return new Object[] {1};
            case 6: return new Object[] {1L, "fingerprint"};
            case 7: case 11: case 12: case 23: case 24: return new Object[] {1L, 1};
            case 8: case 9: case 25: return new Object[] {1L};
            case 10: return new Object[] {1};
            case 15: return new Object[] {1, 1000};
            case 16: return new Object[] {"0011223344556677", 1000};
            case 17: return new Object[] {1, 1, 1000};
            case 18: case 19: return new Object[] {callback};
            case 20: return new Object[] {callback, 1};
            case 21: return new Object[] {1, new String[] {"advertise"}};
            case 22: return new Object[] {new int[] {0, 1}, 1000, 1000};
            default: return new Object[] {1, 1};
        }
    }

    private static void nothingDestructiveIsForwarded() throws RemoteException {
        FakeCms cms = new FakeCms();
        RemoteServiceCompat bridge = bridge(cms);
        List<Integer> codes = new ArrayList<>();
        for (int code = 1; code <= 300; code++) codes.add(code);
        codes.addAll(Arrays.asList(0xfffffd, 0xfffffe, 0xffffff));
        Binder callback = new Binder();
        for (int code : codes) {
            cms.calls.clear();
            Parcel reply = Parcel.obtain();
            check(bridge.transact(code, request(arguments(code, callback)), reply, 0), "not handled: " + code);
            // The same code without arguments, and one-way.
            bridge.transact(code, request(), Parcel.obtain(), 0);
            bridge.transact(code, request(arguments(code, callback)), null, IBinder.FLAG_ONEWAY);
            check(READ_ONLY.containsAll(cms.calls), "v71 call " + code + " reached CMS as " + cms.calls);
            RemoteServiceCompat.Call call = RemoteServiceCompat.Call.of(code);
            if (call == null || call.action != RemoteServiceCompat.Action.READ) {
                check(cms.calls.isEmpty(), "v71 call " + code + " reached CMS as " + cms.calls);
            }
            boolean refused = call == null || call.action == RemoteServiceCompat.Action.REFUSE;
            if (refused) {
                check(reply.contents().size() == 1
                        && reply.contents().get(0) instanceof UnsupportedOperationException, "call " + code + " answered");
            }
        }
        for (int code = -5; code <= 1000; code++) {
            same(READ_ONLY.contains(code), RemoteServiceCompat.mayCallCms(code), "allow-list for " + code);
        }
    }

    private static void refusalsAreFailures() throws RemoteException {
        RemoteServiceCompat bridge = bridge(new FakeCms());
        for (int code : new int[] {14, 26}) {
            Parcel reply = call(bridge, code, 1);
            reply.readException();
            same(0, reply.readInt(), "boolean result of " + code);
        }
        for (int code : new int[] {15, 16, 17}) {
            Parcel reply = call(bridge, code, arguments(code, null));
            reply.readException();
            same(4, reply.readInt(), "pairing result of " + code); // INTERNAL_ERROR
        }
        Parcel reply = call(bridge, 22, arguments(22, null));
        reply.readException();
        same(0, reply.createIntArray().length, "verifyControllersConnectable");
    }

    private static void statusIsConverted() throws RemoteException {
        FakeCms cms = new FakeCms();
        RemoteServiceCompat bridge = bridge(cms);
        List<Object> v71 = Arrays.asList("ok", 1, "id", "fw", "hw", "serial", "imu", 12.5, 80, 3, 2, 2, 6, 1, 3, 0);
        same(v71, call(bridge, 5, 1).contents(), "v71 RemoteStatus");
        same(Arrays.asList("ok", 0), call(bridge, 5, 2).contents(), "unpaired");
        cms.model = 7; // CONTROLLER_RAVEN is 6 in v71
        same(6, call(bridge, 5, 1).contents().get(13), "RAVEN");
        for (int unknown : new int[] {6, 9, 13, 14, -1}) {
            cms.model = unknown;
            same(Arrays.asList("ok", 0), call(bridge, 5, 1).contents(), "model " + unknown);
        }
        cms.model = 1;
        cms.state = 7;
        same(Arrays.asList("ok", 0), call(bridge, 5, 1).contents(), "unknown state");

        // Types v71 does not know would be shown as the first controller.
        cms.calls.clear();
        same(Arrays.asList("ok", 0), call(bridge, 5, 3).contents(), "device type 3");
        check(cms.calls.isEmpty(), "device type 3 reached CMS");
        for (int code = 1; code <= 3; code++) {
            Parcel reply = call(bridge, code);
            reply.readException();
            check(Arrays.equals(new int[] {0, 1, 2}, reply.createIntArray()), "device types of " + code);
        }
        same(Arrays.asList("ok", "type 1"), call(bridge, 4, 1).contents(), "description");

        cms.fail = true;
        same(Arrays.asList("ok", 0), call(bridge, 5, 1).contents(), "CMS refuses");
    }

    private static void callbacksAreShared() throws RemoteException {
        FakeCms cms = new FakeCms();
        RemoteServiceCompat bridge = bridge(cms);
        List<List<Object>> seen = new ArrayList<>();
        class Listener extends Binder {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
                same(1, code, "callback code");
                seen.add(data.contents());
                return true;
            }
        }
        Listener first = new Listener();
        Listener second = new Listener();
        for (Listener listener : new Listener[] {first, first, second}) call(bridge, 18, listener).readException();
        same(1, cms.callbacks.size(), "callbacks registered with CMS");
        check(cms.callbacks.get(0) != first, "CMS got a panel's binder");
        cms.push(1, true);
        same(2, seen.size(), "updates delivered");
        same(Arrays.asList("token:" + CALLBACK, 1, 1, "id", "fw", "hw", "serial", "imu", 12.5, 80, 3, 2, 2, 6, 1, 3, 0),
                seen.get(0), "v71 update");
        call(bridge, 19, first).readException();
        cms.push(1, false);
        same(Arrays.asList("token:" + CALLBACK, 1, 0), seen.get(2), "unpaired update");
        same(3, seen.size(), "updates after unregister");
        second.die();
        cms.push(1, true);
        cms.push(3, true);
        same(3, seen.size(), "updates after death");
        same(Arrays.asList(13), cms.calls, "CMS calls");
    }

    private static void othersAreDenied() throws RemoteException {
        FakeCms cms = new FakeCms();
        RemoteServiceCompat bridge = bridge(cms);
        cms.calls.clear();
        Binder.callingUid = 10999;
        for (int code = 1; code <= 27; code++) {
            Object answer = call(bridge, code, arguments(code, new Binder())).contents().get(0);
            check(answer instanceof SecurityException, "uid 10999 was served call " + code);
        }
        check(cms.calls.isEmpty(), "a denied caller reached CMS");
        Binder.callingUid = 0;
        StringWriter text = new StringWriter();
        PrintWriter out = new PrintWriter(text);
        bridge.dump(null, out, null);
        out.flush();
        check(text.toString().contains("denied callers x27"), text.toString());
        Parcel wrong = Parcel.obtain();
        wrong.writeInterfaceToken("something.else");
        Parcel reply = Parcel.obtain();
        bridge.transact(5, wrong, reply, 0);
        check(reply.contents().get(0) instanceof SecurityException, "wrong interface token accepted");
    }

    private static void panelClientWorks() throws RemoteException {
        FakeCms cms = new FakeCms();
        ServiceManager.SERVICES.clear();
        // CMS itself is up, and must be left alone while the bridge is not.
        ServiceManager.SERVICES.put("OVRRemoteService", cms);
        List<String> seen = new ArrayList<>();
        ControlsV71 client = new ControlsV71((type, info) -> seen.add(type + " " + info.status + " " + info.model));
        Handler.drain();
        Handler.elapse();
        check(cms.calls.isEmpty(), "the client used CMS directly");
        same(-1, client.getBatteryLevel(1), "battery without the bridge");
        same(ControlsV71.TrackingStatus.UNAVAILABLE, client.getTrackingStatus(1), "tracking without the bridge");

        RemoteServiceCompat bridge = bridge(cms);
        ServiceManager.SERVICES.put(RemoteServiceCompat.SERVICE_NAME, bridge);
        Handler.elapse();
        same(Arrays.asList("0 CONNECTED CONTROLLER_JEDI", "1 CONNECTED CONTROLLER_JEDI", "2 null UNAVAILABLE"), seen,
                "first states");
        same(80, client.getBatteryLevel(0), "battery");
        same(-1, client.getBatteryLevel(2), "battery of a missing controller");
        same(ControlsV71.TrackingStatus.POSITION, client.getTrackingStatus(0), "tracking");
        same(ControlsV71.TrackingStatus.ERROR, client.getTrackingStatus(3), "tracking of type 3");

        seen.clear();
        cms.push(0, true); // No change.
        cms.state = 5; // BLOCKED with two errors is not BLOCKED_UPDATE_REQUIRED.
        cms.push(1, true);
        cms.push(0, false);
        Handler.drain();
        same(Arrays.asList("1 UNKNOWN_ERROR CONTROLLER_JEDI", "0 null UNAVAILABLE"), seen, "updates");
        check(!client.resetThumbstickDeadzone(0) && !client.resetThumbstickMaxAdcRangeCalibration(0), "reset");

        seen.clear();
        bridge.die();
        ServiceManager.SERVICES.remove(RemoteServiceCompat.SERVICE_NAME);
        Handler.drain();
        same(Arrays.asList("1 null UNAVAILABLE"), seen, "states after the bridge died");
        same(-1, client.getBatteryLevel(1), "battery after the bridge died");
        cms.state = 3;
        ServiceManager.SERVICES.put(RemoteServiceCompat.SERVICE_NAME, bridge(cms));
        Handler.elapse();
        same(80, client.getBatteryLevel(1), "battery after a restart");
        check(READ_ONLY.containsAll(cms.calls), "CMS calls " + cms.calls);
    }

    public static void main(String[] args) throws Exception {
        check(!RemoteServiceCompat.SERVICE_NAME.equals(RemoteServiceCompat.CMS_SERVICE_NAME), "same service name");
        nothingDestructiveIsForwarded();
        refusalsAreFailures();
        statusIsConverted();
        callbacksAreShared();
        othersAreDenied();
        panelClientWorks();
        for (RemoteServiceCompat.Call call : RemoteServiceCompat.Call.values()) {
            int cms = call.action == RemoteServiceCompat.Action.READ ? RemoteServiceCompat.cmsCode(call)
                    : call == RemoteServiceCompat.Call.REGISTER_STATUS_CALLBACK
                    ? RemoteServiceCompat.CMS_REGISTER_STATUS_CALLBACK : 0;
            System.out.println("TABLE " + call.code + " " + call.method + " " + call.action + " " + cms);
        }
        System.out.println("PASS");
    }
}
