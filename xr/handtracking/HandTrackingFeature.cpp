#include "HandTrackingFeature.h"

#include <string.h>

namespace {

constexpr XrHandEXT kHands[2] = {XR_HAND_LEFT_EXT, XR_HAND_RIGHT_EXT};

}  // namespace

HandTrackingFeature::HandTrackingFeature()
    : createTracker_(nullptr),
      destroyTracker_(nullptr),
      locateJoints_(nullptr),
      trackers_{XR_NULL_HANDLE, XR_NULL_HANDLE},
      jointStorage_{},
      locations_{},
      sourceStates_{},
      active_{false, false},
      lastResult_(XR_ERROR_INITIALIZATION_FAILED) {}

HandTrackingFeature::~HandTrackingFeature() {
    shutdown();
}

int HandTrackingFeature::handIndex(XrHandEXT hand) {
    if (hand == XR_HAND_LEFT_EXT) return 0;
    if (hand == XR_HAND_RIGHT_EXT) return 1;
    return -1;
}

bool HandTrackingFeature::initialize(PFN_xrGetInstanceProcAddr getProc, XrInstance instance, XrSession session) {
    shutdown();
    if (getProc == nullptr || instance == XR_NULL_HANDLE || session == XR_NULL_HANDLE) {
        lastResult_ = XR_ERROR_HANDLE_INVALID;
        return false;
    }

    PFN_xrVoidFunction function = nullptr;
    lastResult_ = getProc(instance, "xrCreateHandTrackerEXT", &function);
    if (XR_FAILED(lastResult_) || function == nullptr) return false;
    createTracker_ = reinterpret_cast<PFN_xrCreateHandTrackerEXT>(function);

    function = nullptr;
    lastResult_ = getProc(instance, "xrDestroyHandTrackerEXT", &function);
    if (XR_FAILED(lastResult_) || function == nullptr) return false;
    destroyTracker_ = reinterpret_cast<PFN_xrDestroyHandTrackerEXT>(function);

    function = nullptr;
    lastResult_ = getProc(instance, "xrLocateHandJointsEXT", &function);
    if (XR_FAILED(lastResult_) || function == nullptr) return false;
    locateJoints_ = reinterpret_cast<PFN_xrLocateHandJointsEXT>(function);

    XrHandTrackingDataSourceEXT requestedSource = XR_HAND_TRACKING_DATA_SOURCE_UNOBSTRUCTED_EXT;
    XrHandTrackingDataSourceInfoEXT sourceInfo;
    memset(&sourceInfo, 0, sizeof(sourceInfo));
    sourceInfo.type = XR_TYPE_HAND_TRACKING_DATA_SOURCE_INFO_EXT;
    sourceInfo.requestedDataSourceCount = 1;
    sourceInfo.requestedDataSources = &requestedSource;

    for (int i = 0; i < 2; ++i) {
        XrHandTrackerCreateInfoEXT createInfo;
        memset(&createInfo, 0, sizeof(createInfo));
        createInfo.type = XR_TYPE_HAND_TRACKER_CREATE_INFO_EXT;
        createInfo.next = &sourceInfo;
        createInfo.hand = kHands[i];
        createInfo.handJointSet = XR_HAND_JOINT_SET_DEFAULT_EXT;
        lastResult_ = createTracker_(session, &createInfo, &trackers_[i]);
        if (XR_FAILED(lastResult_)) {
            shutdown();
            return false;
        }

        memset(&locations_[i], 0, sizeof(locations_[i]));
        locations_[i].type = XR_TYPE_HAND_JOINT_LOCATIONS_EXT;
        locations_[i].jointCount = XR_HAND_JOINT_COUNT_EXT;
        locations_[i].jointLocations = jointStorage_[i];
        memset(&sourceStates_[i], 0, sizeof(sourceStates_[i]));
        sourceStates_[i].type = XR_TYPE_HAND_TRACKING_DATA_SOURCE_STATE_EXT;
        locations_[i].next = &sourceStates_[i];
    }

    lastResult_ = XR_SUCCESS;
    return true;
}

void HandTrackingFeature::shutdown() {
    if (destroyTracker_ != nullptr) {
        for (int i = 0; i < 2; ++i) {
            if (trackers_[i] != XR_NULL_HANDLE) destroyTracker_(trackers_[i]);
        }
    }
    trackers_[0] = XR_NULL_HANDLE;
    trackers_[1] = XR_NULL_HANDLE;
    createTracker_ = nullptr;
    destroyTracker_ = nullptr;
    locateJoints_ = nullptr;
    active_[0] = false;
    active_[1] = false;
}

bool HandTrackingFeature::locate(XrSpace baseSpace, XrTime time) {
    active_[0] = false;
    active_[1] = false;
    if (locateJoints_ == nullptr || baseSpace == XR_NULL_HANDLE) {
        lastResult_ = XR_ERROR_HANDLE_INVALID;
        return false;
    }

    for (int i = 0; i < 2; ++i) {
        memset(&sourceStates_[i], 0, sizeof(sourceStates_[i]));
        sourceStates_[i].type = XR_TYPE_HAND_TRACKING_DATA_SOURCE_STATE_EXT;
        locations_[i].next = &sourceStates_[i];
        locations_[i].isActive = XR_FALSE;

        XrHandJointsLocateInfoEXT locateInfo;
        memset(&locateInfo, 0, sizeof(locateInfo));
        locateInfo.type = XR_TYPE_HAND_JOINTS_LOCATE_INFO_EXT;
        locateInfo.baseSpace = baseSpace;
        locateInfo.time = time;
        lastResult_ = locateJoints_(trackers_[i], &locateInfo, &locations_[i]);
        if (XR_FAILED(lastResult_)) continue;

        active_[i] = locations_[i].isActive == XR_TRUE && sourceStates_[i].isActive == XR_TRUE &&
                     sourceStates_[i].dataSource == XR_HAND_TRACKING_DATA_SOURCE_UNOBSTRUCTED_EXT;
    }
    return active_[0] || active_[1];
}

bool HandTrackingFeature::handActive(XrHandEXT hand) const {
    const int index = handIndex(hand);
    return index >= 0 && active_[index];
}

const XrHandJointLocationsEXT* HandTrackingFeature::locations(XrHandEXT hand) const {
    const int index = handIndex(hand);
    return index >= 0 && active_[index] ? &locations_[index] : nullptr;
}

XrHandTrackingDataSourceEXT HandTrackingFeature::dataSource(XrHandEXT hand) const {
    const int index = handIndex(hand);
    return index >= 0 && active_[index] ? sourceStates_[index].dataSource :
                                          XR_HAND_TRACKING_DATA_SOURCE_MAX_ENUM_EXT;
}
