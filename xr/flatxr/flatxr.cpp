// Minimal OpenXR client: one head-locked quad (VIEW reference space) showing a test card or an Android Surface.
// Talks to the runtime through the loader negotiation entry point, so it needs no OpenXR loader or active_runtime.json.
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>
#include <math.h>
#include <pthread.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

#define XR_NO_PROTOTYPES
#define XR_USE_PLATFORM_ANDROID
#define XR_USE_GRAPHICS_API_OPENGL_ES
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <openxr/openxr_loader_negotiation.h>

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "FlatXr", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "FlatXr", __VA_ARGS__)

namespace {

constexpr int kWidth = 1920, kHeight = 1080;

struct App {
    JavaVM* vm;
    jobject activity;
    char runtime[1024];
    bool desktop;
    bool world; // test card anchored in LOCAL space (6DoF) instead of head-locked VIEW space
    bool shell; // HZOS XR Shell: Android surface swapchain showing HZOS Shell on a world-locked panel (LOCAL)
    pthread_t thread;
    volatile bool stop;
    bool running;

    PFN_xrGetInstanceProcAddr getProc;
    XrInstance instance;
    XrSession session;
    XrSpace view;
    XrSpace headSpace; // VIEW space, only created in world mode so the head pose can be logged in LOCAL space
    bool shellAnchored; // shell panel pose fixed in LOCAL space on the first valid head pose
    XrPosef shellPose;  // where the HZOS XR shell quad is world-locked (LOCAL space)
    XrSwapchain swapchain;
    XrSwapchainImageOpenGLESKHR images[8];
    GLuint framebuffer;
    bool begun;
    EGLDisplay display;
    EGLConfig config;
    EGLContext context;
} g;

bool check(XrResult result, const char* what) {
    if (XR_SUCCEEDED(result)) {
        LOGI("%s: %d", what, result);
        return true;
    }
    LOGE("%s FAILED: %d", what, result);
    return false;
}

template <typename T>
T proc(const char* name) {
    PFN_xrVoidFunction function = nullptr;
    XrResult result = g.getProc(g.instance, name, &function);
    if (XR_FAILED(result) || !function) LOGE("no %s: %d", name, result);
    return reinterpret_cast<T>(function);
}
#define XR(name) proc<PFN_##name>(#name)

bool loadRuntime() {
    void* library = dlopen(g.runtime, RTLD_NOW | RTLD_LOCAL);
    if (!library) {
        LOGE("dlopen: %s", dlerror());
        return false;
    }
    // Android "Context OpenXR client" init: call the forward loader's exported xrInitializeLoaderKHR with the
    // JavaVM/activity before negotiating. Without it libvrapiimpl treats the process as a legacy client and
    // xrCreateInstance refuses XR_KHR_android_create_instance (device-tested: failed -9 by getProc lookup only).
    auto initialize = reinterpret_cast<PFN_xrInitializeLoaderKHR>(dlsym(library, "xrInitializeLoaderKHR"));
    if (initialize) {
        XrLoaderInitInfoAndroidKHR initInfo{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};
        initInfo.applicationVM = g.vm;
        initInfo.applicationContext = g.activity;
        if (!check(initialize(reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&initInfo)),
                   "xrInitializeLoaderKHR")) {
            return false;
        }
    } else {
        LOGE("no exported xrInitializeLoaderKHR");
    }
    auto negotiate = reinterpret_cast<PFN_xrNegotiateLoaderRuntimeInterface>(
        dlsym(library, "xrNegotiateLoaderRuntimeInterface"));
    if (!negotiate) {
        LOGE("no xrNegotiateLoaderRuntimeInterface");
        return false;
    }
    XrNegotiateLoaderInfo loader{XR_LOADER_INTERFACE_STRUCT_LOADER_INFO, XR_LOADER_INFO_STRUCT_VERSION,
                                 sizeof(XrNegotiateLoaderInfo)};
    loader.minInterfaceVersion = 1;
    loader.maxInterfaceVersion = XR_CURRENT_LOADER_RUNTIME_VERSION;
    loader.minApiVersion = XR_MAKE_VERSION(1, 0, 0);
    loader.maxApiVersion = XR_MAKE_VERSION(1, 0x3ff, 0xfff);
    XrNegotiateRuntimeRequest request{XR_LOADER_INTERFACE_STRUCT_RUNTIME_REQUEST, XR_RUNTIME_INFO_STRUCT_VERSION,
                                      sizeof(XrNegotiateRuntimeRequest)};
    if (!check(negotiate(&loader, &request), "xrNegotiateLoaderRuntimeInterface")) return false;
    g.getProc = request.getInstanceProcAddr;
    return g.getProc != nullptr;
}

bool createInstance() {
    // Ask the runtime which instance extensions it actually offers and enable only those. The v2.10 runtime
    // rejects XR_KHR_android_create_instance ("not supported", XR_ERROR_RUNTIME_FAILURE) even after a successful
    // xrInitializeLoaderKHR, so hard-coding the list fails on the headset.
    bool hasCreateInstance = false, hasGles = false, hasSwapchain = false, listed = false;
    auto enumerate = proc<PFN_xrEnumerateInstanceExtensionProperties>("xrEnumerateInstanceExtensionProperties");
    if (enumerate) {
        uint32_t count = 0;
        XrResult result = enumerate(nullptr, 0, &count, nullptr);
        LOGI("xrEnumerateInstanceExtensionProperties -> %d, count=%u", result, count);
        if (XR_SUCCEEDED(result) && count > 0) {
            XrExtensionProperties props[128];
            if (count > 128) count = 128;
            for (uint32_t i = 0; i < count; ++i) memset(&props[i], 0, sizeof(props[i]));
            for (uint32_t i = 0; i < count; ++i) props[i].type = XR_TYPE_EXTENSION_PROPERTIES;
            uint32_t written = 0;
            if (XR_SUCCEEDED(enumerate(nullptr, count, &written, props))) {
                listed = true;
                for (uint32_t i = 0; i < written && i < count; ++i) {
                    LOGI("runtime extension: %s v%u", props[i].extensionName, props[i].extensionVersion);
                    if (!strcmp(props[i].extensionName, XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME)) hasCreateInstance = true;
                    if (!strcmp(props[i].extensionName, XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME)) hasGles = true;
                    if (!strcmp(props[i].extensionName, XR_KHR_ANDROID_SURFACE_SWAPCHAIN_EXTENSION_NAME)) hasSwapchain = true;
                }
            }
        }
    }
    if (!listed) {
        // This runtime's enumerate call reports nothing before the instance exists; the GLES path is core to it.
        hasGles = true;
        hasSwapchain = g.desktop || g.shell;
    }
    const char* extensions[3];
    uint32_t extensionCount = 0;
    if (hasCreateInstance) extensions[extensionCount++] = XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME;
    if (hasGles) extensions[extensionCount++] = XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME;
    if ((g.desktop || g.shell) && hasSwapchain)
        extensions[extensionCount++] = XR_KHR_ANDROID_SURFACE_SWAPCHAIN_EXTENSION_NAME;
    LOGI("enabling %u extensions (create_instance=%d gles=%d swapchain=%d)", extensionCount, hasCreateInstance,
         hasGles, hasSwapchain);
    XrInstanceCreateInfoAndroidKHR android{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};
    android.applicationVM = g.vm;
    android.applicationActivity = g.activity;
    XrInstanceCreateInfo info{XR_TYPE_INSTANCE_CREATE_INFO, hasCreateInstance ? &android : nullptr};
    strcpy(info.applicationInfo.applicationName, "HZOS Flat XR");
    strcpy(info.applicationInfo.engineName, "none");
    info.applicationInfo.apiVersion = XR_MAKE_VERSION(1, 0, 34);
    info.enabledExtensionCount = extensionCount;
    info.enabledExtensionNames = extensions;
    auto create = XR(xrCreateInstance);
    return create && check(create(&info, &g.instance), "xrCreateInstance");
}

bool createEgl() {
    g.display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    eglInitialize(g.display, nullptr, nullptr);
    const EGLint config[] = {EGL_RENDERABLE_TYPE, 0x40 /* ES3 */, EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RED_SIZE, 8,
                             EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE};
    EGLint count = 0;
    eglChooseConfig(g.display, config, &g.config, 1, &count);
    const EGLint context[] = {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE};
    g.context = eglCreateContext(g.display, g.config, EGL_NO_CONTEXT, context);
    const EGLint size[] = {EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE};
    EGLSurface surface = eglCreatePbufferSurface(g.display, g.config, size);
    if (count && eglMakeCurrent(g.display, surface, surface, g.context)) return true;
    LOGE("EGL setup failed: %#x", eglGetError());
    return false;
}

bool createSession(JNIEnv* env) {
    XrSystemGetInfo systemInfo{XR_TYPE_SYSTEM_GET_INFO};
    systemInfo.formFactor = XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;
    XrSystemId system = XR_NULL_SYSTEM_ID;
    if (!check(XR(xrGetSystem)(g.instance, &systemInfo, &system), "xrGetSystem")) return false;

    XrGraphicsRequirementsOpenGLESKHR requirements{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};
    if (!check(XR(xrGetOpenGLESGraphicsRequirementsKHR)(g.instance, system, &requirements), "graphics requirements"))
        return false;
    if (!createEgl()) return false;

    XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};
    binding.display = g.display;
    binding.config = g.config;
    binding.context = g.context;
    XrSessionCreateInfo sessionInfo{XR_TYPE_SESSION_CREATE_INFO, &binding};
    sessionInfo.systemId = system;
    if (!check(XR(xrCreateSession)(g.instance, &sessionInfo, &g.session), "xrCreateSession")) return false;

    // VIEW: the layer is locked to the head (default, legacy test card). world: LOCAL space, whose origin is the
    // head pose at session start with -Z forward and +Y up, so the layers stay put in the room and head tracking
    // (orientation and position) shows as real parallax / room-relative movement.
    XrReferenceSpaceCreateInfo spaceInfo{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
    spaceInfo.referenceSpaceType = g.world ? XR_REFERENCE_SPACE_TYPE_LOCAL : XR_REFERENCE_SPACE_TYPE_VIEW;
    spaceInfo.poseInReferenceSpace.orientation.w = 1;
    if (!check(XR(xrCreateReferenceSpace)(g.session, &spaceInfo, &g.view), "xrCreateReferenceSpace")) return false;
    if (g.world) {
        XrReferenceSpaceCreateInfo headInfo{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};
        headInfo.referenceSpaceType = XR_REFERENCE_SPACE_TYPE_VIEW;
        headInfo.poseInReferenceSpace.orientation.w = 1;
        if (!check(XR(xrCreateReferenceSpace)(g.session, &headInfo, &g.headSpace), "xrCreateReferenceSpace VIEW"))
            return false;
    }

    XrSwapchainCreateInfo chain{XR_TYPE_SWAPCHAIN_CREATE_INFO};
    chain.width = kWidth;
    chain.height = kHeight;
    if (g.desktop || g.shell) {
        // Surface-backed composition layer: Android (SurfaceFlinger / VirtualDisplay) fills the swapchain images.
        jobject surface = nullptr;
        if (!check(XR(xrCreateSwapchainAndroidSurfaceKHR)(g.session, &chain, &g.swapchain, &surface),
                   "xrCreateSwapchainAndroidSurfaceKHR"))
            return false;
        jmethodID ready = env->GetMethodID(env->GetObjectClass(g.activity), "onQuadSurface", "(Landroid/view/Surface;II)V");
        env->CallVoidMethod(g.activity, ready, surface, kWidth, kHeight);
        if (env->ExceptionCheck()) {
            env->ExceptionDescribe();
            env->ExceptionClear();
            return false;
        }
        return true;
    }
    chain.usageFlags = XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT | XR_SWAPCHAIN_USAGE_SAMPLED_BIT;
    chain.format = GL_SRGB8_ALPHA8;
    chain.sampleCount = chain.faceCount = chain.arraySize = chain.mipCount = 1;
    if (!check(XR(xrCreateSwapchain)(g.session, &chain, &g.swapchain), "xrCreateSwapchain")) return false;
    for (auto& image : g.images) image.type = XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR;
    uint32_t count = 0;
    if (!check(XR(xrEnumerateSwapchainImages)(g.swapchain, 8, &count,
                                              reinterpret_cast<XrSwapchainImageBaseHeader*>(g.images)),
               "xrEnumerateSwapchainImages"))
        return false;
    glGenFramebuffers(1, &g.framebuffer);
    return true;
}

void fill(int x, int y, int w, int h, float r, float gr, float b) {
    glScissor(x, y, w, h);
    glClearColor(r, gr, b, 1);
    glClear(GL_COLOR_BUFFER_BIT);
}

// White frame, colour bars, and a block that moves so that a frozen picture is easy to spot.
void drawTestCard(uint32_t image, long frame) {
    glBindFramebuffer(GL_FRAMEBUFFER, g.framebuffer);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, g.images[image].image, 0);
    glEnable(GL_SCISSOR_TEST);
    fill(0, 0, kWidth, kHeight, 1, 1, 1);
    fill(20, 20, kWidth - 40, kHeight - 40, 0.02f, 0.03f, 0.06f);
    const float bars[6][3] = {{1, 0, 0}, {1, 1, 0}, {0, 1, 0}, {0, 1, 1}, {0, 0, 1}, {1, 0, 1}};
    for (int i = 0; i < 6; i++) fill(120 + i * 280, 420, 280, 500, bars[i][0], bars[i][1], bars[i][2]);
    fill(120 + int(frame * 6 % (kWidth - 360)), 160, 120, 120, 1, 1, 1);
    glDisable(GL_SCISSOR_TEST);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glFlush();
}

void pollEvents() {
    static auto poll = XR(xrPollEvent);
    XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};
    while (poll(g.instance, &event) == XR_SUCCESS) {
        if (event.type == XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED) {
            auto state = reinterpret_cast<XrEventDataSessionStateChanged*>(&event)->state;
            LOGI("session state %d (1 idle 2 ready 3 synchronized 4 visible 5 focused 6 stopping)", state);
            if (state == XR_SESSION_STATE_READY) {
                XrSessionBeginInfo begin{XR_TYPE_SESSION_BEGIN_INFO};
                begin.primaryViewConfigurationType = XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;
                g.begun = check(XR(xrBeginSession)(g.session, &begin), "xrBeginSession");
            } else if (state == XR_SESSION_STATE_STOPPING) {
                check(XR(xrEndSession)(g.session), "xrEndSession");
                g.begun = false;
            } else if (state == XR_SESSION_STATE_EXITING || state == XR_SESSION_STATE_LOSS_PENDING) {
                g.stop = true;
            }
        } else {
            LOGI("event type %d", event.type);
        }
        event = {XR_TYPE_EVENT_DATA_BUFFER};
    }
}

bool renderFrame(long frame) {
    static auto waitFrame = XR(xrWaitFrame);
    static auto beginFrame = XR(xrBeginFrame);
    static auto endFrame = XR(xrEndFrame);
    static auto acquire = XR(xrAcquireSwapchainImage);
    static auto waitImage = XR(xrWaitSwapchainImage);
    static auto release = XR(xrReleaseSwapchainImage);

    XrFrameState state{XR_TYPE_FRAME_STATE};
    XrResult result = waitFrame(g.session, nullptr, &state);
    if (XR_SUCCEEDED(result)) result = beginFrame(g.session, nullptr);
    if (XR_FAILED(result)) return check(result, "xrWaitFrame/xrBeginFrame");
    if (g.shell && !g.shellAnchored) {
        // This runtime's LOCAL space is not reset per session, so the panel is not put at a fixed LOCAL
        // spot. On the first valid head pose, face it upright and world-lock it 1.8 m directly ahead of
        // the wearer at eye level: straight in front when launched from the dock while being worn.
        static auto locateHead = XR(xrLocateSpace);
        XrSpaceLocation head{XR_TYPE_SPACE_LOCATION};
        const XrSpaceLocationFlags kPoseValid =
            XR_SPACE_LOCATION_ORIENTATION_VALID_BIT | XR_SPACE_LOCATION_POSITION_VALID_BIT;
        if (locateHead && XR_SUCCEEDED(locateHead(g.headSpace, g.view, state.predictedDisplayTime, &head)) &&
            (head.locationFlags & kPoseValid) == kPoseValid) {
            const float x = head.pose.orientation.x, y = head.pose.orientation.y, z = head.pose.orientation.z,
                        w = head.pose.orientation.w;
            // Forward vector of the head quaternion, flattened to heading (yaw about +Y).
            const float forwardX = -2.0f * (x * z + w * y);
            const float forwardZ = 2.0f * (x * x + y * y) - 1.0f;
            const float yaw = atan2f(-forwardX, -forwardZ);
            const float kDistance = 1.8f;
            g.shellPose.orientation = {0.0f, sinf(yaw * 0.5f), 0.0f, cosf(yaw * 0.5f)};
            g.shellPose.position = {head.pose.position.x - sinf(yaw) * kDistance, head.pose.position.y,
                                    head.pose.position.z - cosf(yaw) * kDistance};
            g.shellAnchored = true;
            LOGI("XR shell anchored 1.8 m ahead: head=(%.3f, %.3f, %.3f) yaw=%.1f deg pos=(%.3f, %.3f, %.3f)",
                 head.pose.position.x, head.pose.position.y, head.pose.position.z, yaw * 57.29578f,
                 g.shellPose.position.x, g.shellPose.position.y, g.shellPose.position.z);
        }
    }
    if (!g.desktop && !g.shell && state.shouldRender) {
        uint32_t image = 0;
        XrSwapchainImageWaitInfo wait{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO, nullptr, XR_INFINITE_DURATION};
        if (XR_SUCCEEDED(acquire(g.swapchain, nullptr, &image)) && XR_SUCCEEDED(waitImage(g.swapchain, &wait))) {
            drawTestCard(image, frame);
            release(g.swapchain, nullptr);
        }
    }
    // One quad in VIEW space (default / desktop). In world mode the same test card is shown on three quads at
    // different positions, depths and yaw angles in LOCAL space: moving the head gives true stereo parallax.
    XrCompositionLayerQuad quads[3] = {};
    for (int i = 0; i < 3; ++i) quads[i].type = XR_TYPE_COMPOSITION_LAYER_QUAD;
    int quadCount = 1;
    if (g.shell) {
        // HZOS XR Shell: the HZOS Shell + v71 dock (drawn by an Android VirtualDisplay into the swapchain surface)
        // as one world-locked 16:9 panel 1.8 m ahead of the head pose when the session opened (g.view is LOCAL).
        const float kWidthMeters = 1.9f;
        quads[0].space = g.view;
        quads[0].eyeVisibility = XR_EYE_VISIBILITY_BOTH;
        quads[0].subImage.swapchain = g.swapchain;
        quads[0].subImage.imageRect.extent = {kWidth, kHeight};
        quads[0].pose = g.shellPose;
        quads[0].size = {kWidthMeters, kWidthMeters * (float)kHeight / (float)kWidth};
    } else if (g.world && !g.desktop) {
        struct Placement { float x, y, z, yawDeg, w, h; };
        const Placement places[3] = {
            {0.0f, 0.0f, -2.4f, 0.0f, 2.4f, 1.35f},     // straight ahead, 2.4 m
            {-1.5f, 0.25f, -1.7f, 38.0f, 1.3f, 0.73f},  // left, closer, turned toward the viewer
            {1.8f, -0.25f, -3.2f, -32.0f, 1.8f, 1.01f}, // right, farther, turned toward the viewer
        };
        quadCount = 3;
        for (int i = 0; i < 3; ++i) {
            float half = places[i].yawDeg * 0.5f * 3.14159265f / 180.0f;
            quads[i].space = g.view;
            quads[i].eyeVisibility = XR_EYE_VISIBILITY_BOTH;
            quads[i].subImage.swapchain = g.swapchain;
            quads[i].subImage.imageRect.extent = {kWidth, kHeight};
            quads[i].pose.position = {places[i].x, places[i].y, places[i].z};
            quads[i].pose.orientation = {0.0f, sinf(half), 0.0f, cosf(half)};
            quads[i].size = {places[i].w, places[i].h};
        }
    } else {
        quads[0].space = g.view;
        quads[0].eyeVisibility = XR_EYE_VISIBILITY_BOTH;
        quads[0].subImage.swapchain = g.swapchain;
        quads[0].subImage.imageRect.extent = {kWidth, kHeight};
        quads[0].pose.orientation.w = 1;
        quads[0].pose.position.z = -2;
        quads[0].size = {2.4f, 1.35f};
    }
    const XrCompositionLayerBaseHeader* layers[] = {
        reinterpret_cast<XrCompositionLayerBaseHeader*>(&quads[0]),
        reinterpret_cast<XrCompositionLayerBaseHeader*>(&quads[1]),
        reinterpret_cast<XrCompositionLayerBaseHeader*>(&quads[2]),
    };
    XrFrameEndInfo end{XR_TYPE_FRAME_END_INFO};
    end.displayTime = state.predictedDisplayTime;
    end.environmentBlendMode = XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
    end.layerCount = state.shouldRender ? static_cast<uint32_t>(quadCount) : 0;
    end.layers = layers;
    result = endFrame(g.session, &end);
    if (frame % 300 == 0) {
        LOGI("frame %ld, shouldRender=%d, xrEndFrame=%d, quads=%d", frame, state.shouldRender, result, quadCount);
        if (g.shell)
            LOGI("XR shell panel: LOCAL pos=(%.2f, %.2f, %.2f) quat=(%.3f, %.3f, %.3f, %.3f) size 1.9x1.07 m",
                 g.shellPose.position.x, g.shellPose.position.y, g.shellPose.position.z,
                 g.shellPose.orientation.x, g.shellPose.orientation.y, g.shellPose.orientation.z,
                 g.shellPose.orientation.w);
        if (g.world) {
            static auto locate = XR(xrLocateSpace);
            XrSpaceLocation location{XR_TYPE_SPACE_LOCATION};
            XrResult located = locate ? locate(g.headSpace, g.view, state.predictedDisplayTime, &location) : XR_ERROR_FUNCTION_UNSUPPORTED;
            LOGI("head pose in LOCAL: result=%d flags=0x%llx pos=(%.3f, %.3f, %.3f) quat=(%.3f, %.3f, %.3f, %.3f)",
                 located, static_cast<unsigned long long>(location.locationFlags), location.pose.position.x,
                 location.pose.position.y, location.pose.position.z, location.pose.orientation.x,
                 location.pose.orientation.y, location.pose.orientation.z, location.pose.orientation.w);
        }
    }
    return XR_SUCCEEDED(result) || check(result, "xrEndFrame");
}

void* run(void*) {
    JNIEnv* env = nullptr;
    g.vm->AttachCurrentThread(&env, nullptr);
    if (loadRuntime() && createInstance() && createSession(env)) {
        LOGI("waiting for the session to become ready");
        long frame = 0;
        while (!g.stop) {
            pollEvents();
            if (!g.begun)
                usleep(20000);
            else if (!renderFrame(frame++))
                break;
        }
    }
    if (g.session) XR(xrDestroySession)(g.session);
    if (g.instance) XR(xrDestroyInstance)(g.instance);
    LOGI("render thread finished");
    g.vm->DetachCurrentThread();
    return nullptr;
}

}  // namespace

extern "C" JNIEXPORT void JNICALL Java_com_hzos_flatxr_FlatXrActivity_nativeStart(JNIEnv* env, jobject activity,
                                                                                 jstring runtime, jboolean desktop,
                                                                                 jboolean world, jboolean shell) {
    if (g.running) return;
    env->GetJavaVM(&g.vm);
    g.activity = env->NewGlobalRef(activity);
    g.desktop = desktop;
    g.shell = shell;
    g.world = world || shell; // shell mode is always a LOCAL-space (world-locked) panel
    g.shellAnchored = false;
    g.shellPose.orientation = {0.0f, 0.0f, 0.0f, 1.0f};
    g.shellPose.position = {0.0f, 0.0f, -1.8f}; // fallback until the first valid head pose anchors it
    LOGI("nativeStart desktop=%d world=%d shell=%d", desktop, world, shell);
    const char* path = env->GetStringUTFChars(runtime, nullptr);
    snprintf(g.runtime, sizeof(g.runtime), "%s", path);
    env->ReleaseStringUTFChars(runtime, path);
    g.running = pthread_create(&g.thread, nullptr, run, nullptr) == 0;
}

extern "C" JNIEXPORT void JNICALL Java_com_hzos_flatxr_FlatXrActivity_nativeStop(JNIEnv*, jobject) {
    // The runtime cannot be re-initialised reliably in one process, so a new launch gets a new process.
    g.stop = true;
    if (g.running) pthread_join(g.thread, nullptr);
    _exit(0);
}
