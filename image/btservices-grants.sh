#!/system/bin/sh

for permission in \
    BLUETOOTH_CONNECT \
    BLUETOOTH_SCAN \
    BLUETOOTH_ADVERTISE \
    READ_CONTACTS \
    WRITE_CONTACTS \
    READ_CALL_LOG \
    WRITE_CALL_LOG \
    READ_SMS \
    RECEIVE_SMS \
    SEND_SMS \
    GET_ACCOUNTS \
    ACCESS_FINE_LOCATION \
    ACCESS_COARSE_LOCATION \
    POST_NOTIFICATIONS \
    READ_EXTERNAL_STORAGE \
    WRITE_EXTERNAL_STORAGE; do
    if ! /system/bin/pm grant --user 0 com.android.bluetooth "android.permission.${permission}"; then
        /system/bin/log -t HZOS-BtServices "permission grant failed: ${permission}"
    fi
done
