# Hand tracking: client capability gate and offline fix

## Finding

There are two observed gates before this client can produce hand samples.
First, `FlatXr` declares no hand-tracking manifest feature, enables no hand
extension, and creates no hand tracker. The saved run reports
`ControllersOnly`, `feature flag set to 0`, and `sethandmanifest 0`. Second,
the runtime's input settings query Gatekeeper values and logs that
`arvr_gk_hand_tracking_valid_flags` and
`oculus_mobile_enable_hand_emulation_of_controllers` are not cached, followed
by `HANDTRACKING: NO`. The missing client contract is directly fixable in this
repo; the absent Gatekeeper values are a separate runtime configuration gate
that cannot be safely fabricated offline.

The downstream causal link to the VROS timeout remains inferred: the client
contract and Gatekeeper checks both fail in the same run as the tracking
service's disabled status. The PAL provider and MR service are not the current
fix: the exact
`ITrackedDataSource.hands.so` is absent from the v2.10 OTA, while the earlier
run with MRSS connected still left the engine in `CREATED` with zero frames.
Those prior findings are retained in
[HAND_TRACKING_VROS.md](HAND_TRACKING_VROS.md).

## Evidence

| Status | Evidence |
| --- | --- |
| **Verified: stock binary and manifest carry hand-tracking identifiers.** | The stock `VrDriver.apk` is in `odm/apex/com.meta.xr.apex` in `artifacts/ota/extracted/q2_52371960014100150`. Its arm64 `libvrapiimpl.so` contains `XR_EXT_hand_tracking`, `XR_EXT_hand_tracking_data_source`, and `XR_FB_hand_tracking`. The staged driver's `libvrapiimpl.so` is byte-identical to the stock OTA member (SHA-256 `f6e3a393520be8ad0350cdd24f1ad09ac0dcf02e653d5269d9f3b1c4697462c5`). The stock VrDriver manifest declares `oculus.software.handtracking` with `required=false`. These binary/manifest facts do not prove that the Quest 2 runtime will expose both extensions to the patched app. |
| **Verified: the app manifest is missing that contract.** | `xr/flatxr/AndroidManifest.xml` has no `oculus.software.handtracking` feature and no `com.oculus.permission.HAND_TRACKING` request. `xr/flatxr/flatxr.cpp` enables only the extensions it names in its four-entry list; it has no hand tracker create/locate calls. It also caps its extension enumeration at 128 entries, while the saved runtime reports 206. |
| **Verified: the live client says hands are absent.** | In `C:\Users\User\AppData\Local\Temp\opencode\hzos_device_test\wm_all.txt`, FlatXr PID 11216 logs `HANDTRACKING: enabled input settings, setting hand mode control settings to ControllersOnly` (line 3916), then `feature flag set to 0` and `sethandmanifest 0` (3942-3943). Its extension query reports 206 entries but enables one extension in flat mode (3068-3069). |
| **Verified: runtime Gatekeeper values are missing in the same run.** | `wm_all.txt` lines 3801-3808 report both `oculus_mobile_enable_hand_emulation_of_controllers` and `arvr_gk_hand_tracking_valid_flags` as not cached; the latter is followed by `HANDTRACKING: NO`. The stock v2.10 staged `params_names_v4_u0.txt` includes both keys, and `params_map.txt` carries their parameter metadata. This proves the runtime queried them and did not have cached values; it does not establish what values Meta's service would return. |
| **Verified: the service never activates in the saved run.** | `lc_hands6.txt` records `Tracking Service reports hands DISABLED`, `New VROS control status: hands disabled`, then `going to hand mode since no controllers connected`; the modality request times out five seconds later (3584-3589, 3931). `track_pal2.txt` reports `frequency_mode="zero"`, `num_frames_received_hand=0`, and `state_translator="CREATED"` (616, 623, 626). |
| **Verified: stock's hand feature metadata is explicit.** | The v2.10 OTA's `system_ext/app/ExtraPermissions/ExtraPermissions.apk` requests `com.oculus.permission.HAND_TRACKING` and declares `oculus.software.handtracking` as an optional feature. The saved v71 platform resource manifest declares the permission with protection level 0 (normal); the integration patch mirrors that level for the GSI. |
| **Inferred: these gates explain the VROS timeout.** | The system preference seed was already true, but FlatXr says `sethandmanifest 0`, while the runtime also reports `HANDTRACKING: NO` because Gatekeeper values are absent. `ServiceInputManager_Modality` processes the hand transition and the tracking service remains disabled. Enabling and sampling the stock optical OpenXR extension tests the client-contract part; the remaining Gatekeeper state must come from the authentic runtime configuration path. |

## Offline implementation

Added [`HandTrackingFeature.h`](../xr/handtracking/HandTrackingFeature.h) and
[`HandTrackingFeature.cpp`](../xr/handtracking/HandTrackingFeature.cpp). The
class creates left and right `XR_EXT_hand_tracking` trackers, requests only
`XR_HAND_TRACKING_DATA_SOURCE_UNOBSTRUCTED_EXT`, and accepts a sample only
when the runtime reports that optical source active. An inactive hand returns
no locations. There is no mock pose or controller-derived fallback.

The source compiled with the Android NDK for `aarch64-linux-android29` using
`-Wall -Wextra -Werror -fno-exceptions -fno-rtti`. Integration into `FlatXr`
and `stage.py` is intentionally left as the exact patch below because those
files are currently owned by parallel work. The patch also removes the
128-extension cap so the client inspects all 206 extensions instead of
silently missing entries after index 127. This patch does
not supply Gatekeeper values: if they remain uncached, the client may expose
and sample the hand API while VROS still refuses to enable the tracking engine.

## Exact integration patch

```diff
diff --git a/xr/flatxr/AndroidManifest.xml b/xr/flatxr/AndroidManifest.xml
--- a/xr/flatxr/AndroidManifest.xml
+++ b/xr/flatxr/AndroidManifest.xml
@@
     <uses-permission android:name="com.oculus.permission.READ_SETTINGS" />
+    <uses-permission android:name="com.oculus.permission.HAND_TRACKING" />
@@
     <uses-feature android:name="android.hardware.vr.headtracking" android:required="false" />
+    <uses-feature android:name="oculus.software.handtracking" android:required="false" />
diff --git a/xr/permissions.xml b/xr/permissions.xml
--- a/xr/permissions.xml
+++ b/xr/permissions.xml
@@
 <manifest xmlns:android="http://schemas.android.com/apk/res/android" package="com.hzos.xr.permissions">
+    <!-- Stock v71 declares HAND_TRACKING as a normal permission (protectionLevel 0). -->
+    <permission android:name="com.oculus.permission.HAND_TRACKING" android:protectionLevel="normal" />
 @PERMISSIONS@
diff --git a/xr/stage.py b/xr/stage.py
--- a/xr/stage.py
+++ b/xr/stage.py
@@
 ALREADY_DECLARED_PERMISSIONS = frozenset({
+    "com.oculus.permission.HAND_TRACKING",
     "com.oculus.permission.READ_FOCUS_STATE",
@@
-    compile_native([HERE / "flatxr/flatxr.cpp"], library, "-I", include, "-llog", "-lEGL", "-lGLESv3", "-landroid", "-ldl",
+    compile_native([HERE / "flatxr/flatxr.cpp", HERE / "handtracking/HandTrackingFeature.cpp"], library,
+                   "-I", include, "-llog", "-lEGL", "-lGLESv3", "-landroid", "-ldl",
                    static_cxx=True)
diff --git a/xr/flatxr/flatxr.cpp b/xr/flatxr/flatxr.cpp
--- a/xr/flatxr/flatxr.cpp
+++ b/xr/flatxr/flatxr.cpp
@@
 #include <unistd.h>
+#include <vector>
@@
 #include <openxr/openxr_platform.h>
+#include "../handtracking/HandTrackingFeature.h"
 #include <openxr/openxr_loader_negotiation.h>
@@
     bool environmentRequested;
     bool equirectExtension;
+    bool handTrackingEnabled;
@@
     XrInstance instance;
     XrSession session;
+    HandTrackingFeature hands;
@@
-    bool hasCreateInstance = false, hasGles = false, hasSwapchain = false, hasEquirect = false, listed = false;
+    bool hasCreateInstance = false, hasGles = false, hasSwapchain = false, hasEquirect = false;
+    bool hasHandTracking = false, hasHandTrackingDataSource = false, listed = false;
@@
-            XrExtensionProperties props[128];
-            if (count > 128) count = 128;
-            for (uint32_t i = 0; i < count; ++i) memset(&props[i], 0, sizeof(props[i]));
-            for (uint32_t i = 0; i < count; ++i) props[i].type = XR_TYPE_EXTENSION_PROPERTIES;
+            std::vector<XrExtensionProperties> props(count);
+            for (uint32_t i = 0; i < count; ++i) {
+                memset(&props[i], 0, sizeof(props[i]));
+                props[i].type = XR_TYPE_EXTENSION_PROPERTIES;
+            }
             uint32_t written = 0;
-            if (XR_SUCCEEDED(enumerate(nullptr, count, &written, props))) {
+            if (XR_SUCCEEDED(enumerate(nullptr, count, &written, props.data()))) {
@@
                     if (!strcmp(props[i].extensionName, XR_KHR_COMPOSITION_LAYER_EQUIRECT_EXTENSION_NAME)) hasEquirect = true;
+                    if (!strcmp(props[i].extensionName, XR_EXT_HAND_TRACKING_EXTENSION_NAME)) hasHandTracking = true;
+                    if (!strcmp(props[i].extensionName, XR_EXT_HAND_TRACKING_DATA_SOURCE_EXTENSION_NAME))
+                        hasHandTrackingDataSource = true;
                 }
@@
-    const char* extensions[4];
+    g.handTrackingEnabled = hasHandTracking && hasHandTrackingDataSource;
+    const char* extensions[6];
@@
     if (g.equirectExtension) extensions[extensionCount++] = XR_KHR_COMPOSITION_LAYER_EQUIRECT_EXTENSION_NAME;
+    if (g.handTrackingEnabled) {
+        extensions[extensionCount++] = XR_EXT_HAND_TRACKING_EXTENSION_NAME;
+        extensions[extensionCount++] = XR_EXT_HAND_TRACKING_DATA_SOURCE_EXTENSION_NAME;
+    }
@@
-    LOGI("enabling %u extensions (create_instance=%d gles=%d swapchain=%d equirect=%d)", extensionCount,
-         hasCreateInstance, hasGles, hasSwapchain, g.equirectExtension);
+    LOGI("enabling %u extensions (create_instance=%d gles=%d swapchain=%d equirect=%d hand_tracking=%d)",
+         extensionCount, hasCreateInstance, hasGles, hasSwapchain, g.equirectExtension, g.handTrackingEnabled);
@@
     if (!check(XR(xrCreateSession)(g.instance, &sessionInfo, &g.session), "xrCreateSession")) return false;
+    if (g.handTrackingEnabled) {
+        const bool ready = g.hands.initialize(g.getProc, g.instance, g.session);
+        LOGI("optical hand trackers initialized=%d result=%d", ready, g.hands.lastResult());
+    } else {
+        LOGI("optical hand tracking unavailable: both required extensions were not exposed");
+    }
@@
     if (XR_FAILED(result)) return check(result, "xrWaitFrame/xrBeginFrame");
+    const bool realOpticalHands = g.handTrackingEnabled &&
+        g.hands.locate(g.view, state.predictedDisplayTime);
+    if (g.handTrackingEnabled && frame % 120 == 0) {
+        LOGI("optical hand samples: active=%d left=%d right=%d", realOpticalHands,
+             g.hands.handActive(XR_HAND_LEFT_EXT), g.hands.handActive(XR_HAND_RIGHT_EXT));
+    }
@@
-    if (g.session) XR(xrDestroySession)(g.session);
+    g.hands.shutdown();
+    if (g.session) XR(xrDestroySession)(g.session);
```

## Device verification

This is a parent-owned device test. Rebuild/stage after the integration patch,
then install the updated permissions APK before FlatXr and restart with the
existing guarded `hzxr.sh` flow. Keep the existing preference seed and PAL
selector unchanged; do not send guessed Binder transactions.

```powershell
python -u -X utf8 hzos.py validate
python xr\stage.py apks
adb push artifacts\xr\stage\apks\HzosXrPermissions.apk /data/local/tmp/HzosXrPermissions.apk
adb push artifacts\xr\stage\apks\FlatXr.apk /data/local/tmp/FlatXr.apk
adb shell sh /data/local/tmp/hzxr/tools/hzxr.sh stop
adb shell pm install -r /data/local/tmp/HzosXrPermissions.apk
adb shell pm install -r /data/local/tmp/FlatXr.apk
adb shell sh /data/local/tmp/hzxr/tools/hzxr.sh start
adb logcat -b all -d | grep -E 'XR_EXT_hand_tracking|hand_tracking=|optical hand|sethandmanifest|Tracking Service reports hands|New VROS control status|pending modality OS change timed out'
adb shell 'dumpsys tracking > /data/local/tmp/handtracking.dump'
adb shell 'grep -E "frequency_mode|camera_fps|num_frames_received_hand|running_assets_initialized|state_translator" /data/local/tmp/handtracking.dump'
```

With a real hand visible to the headset, the client-side success criteria are
both extensions enabled, tracker initialization result `0`, runtime
`sethandmanifest 1`, and at least one active optical sample. The end-to-end
success criteria additionally require `Tracking Service reports hands ENABLED`
and `dumpsys tracking` advancing beyond `CREATED`/zero frames. Check the same
log for the missing Gatekeeper messages: if those remain and VROS remains
disabled, the integration fixed the app contract but the authentic runtime
configuration is still the blocker. Do not inject guessed Gatekeeper values
or mark hand tracking working based on the manifest or extension name alone.
Inactive hands must remain absent.
