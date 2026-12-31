package android.os;

import java.util.ArrayList;
import java.util.List;

/** Keeps typed values, so that reading something other than what was written fails instead of returning junk. */
public final class Parcel {
    private final List<Object> values = new ArrayList<>();
    private int position;

    public static Parcel obtain() {
        return new Parcel();
    }

    public void recycle() {
        clear();
    }

    void clear() {
        values.clear();
        position = 0;
    }

    public List<Object> contents() {
        return new ArrayList<>(values);
    }

    public int dataAvail() {
        return values.size() - position;
    }

    private <T> T next(Class<T> type) {
        if (position >= values.size()) throw new IllegalStateException("read past the end");
        Object value = values.get(position++);
        if (value != null && !type.isInstance(value)) {
            throw new IllegalStateException("read " + type.getSimpleName() + ", found " + value);
        }
        return type.cast(value);
    }

    public void writeInterfaceToken(String name) {
        values.add("token:" + name);
    }

    public void enforceInterface(String name) {
        if (!("token:" + name).equals(next(String.class))) throw new SecurityException("wrong interface");
    }

    public void writeInt(int value) {
        values.add(value);
    }

    public int readInt() {
        return next(Integer.class);
    }

    public void writeLong(long value) {
        values.add(value);
    }

    public void writeDouble(double value) {
        values.add(value);
    }

    public double readDouble() {
        return next(Double.class);
    }

    public void writeString(String value) {
        values.add(value);
    }

    public String readString() {
        return next(String.class);
    }

    public void writeStrongBinder(IBinder value) {
        values.add(value);
    }

    public IBinder readStrongBinder() {
        return next(IBinder.class);
    }

    public void writeIntArray(int[] value) {
        values.add(value);
    }

    public int[] createIntArray() {
        return next(int[].class);
    }

    public void writeStringArray(String[] value) {
        values.add(value);
    }

    public void writeNoException() {
        values.add("ok");
    }

    public void writeException(Exception e) {
        values.add(e);
    }

    public void readException() {
        Object value = next(Object.class);
        if (value instanceof RuntimeException) throw (RuntimeException) value;
        if (!"ok".equals(value)) throw new IllegalStateException("no exception header, found " + value);
    }
}
