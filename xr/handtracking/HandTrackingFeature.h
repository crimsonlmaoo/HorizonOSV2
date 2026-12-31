#pragma once

#include <openxr/openxr.h>

// Real optical-hand tracking for an OpenXR client.
//
// The runtime must expose and the caller must enable both
// XR_EXT_hand_tracking and XR_EXT_hand_tracking_data_source. This class asks
// for the unobstructed (optical) source only and returns no sample unless the
// runtime confirms that source is active.
class HandTrackingFeature final {
public:
    HandTrackingFeature();
    ~HandTrackingFeature();

    HandTrackingFeature(const HandTrackingFeature&) = delete;
    HandTrackingFeature& operator=(const HandTrackingFeature&) = delete;

    bool initialize(PFN_xrGetInstanceProcAddr getProc, XrInstance instance, XrSession session);
    void shutdown();

    // Locate both hands at this frame's predicted display time. A true return
    // means at least one real unobstructed hand sample is active.
    bool locate(XrSpace baseSpace, XrTime time);

    bool handActive(XrHandEXT hand) const;
    const XrHandJointLocationsEXT* locations(XrHandEXT hand) const;
    XrHandTrackingDataSourceEXT dataSource(XrHandEXT hand) const;
    XrResult lastResult() const { return lastResult_; }

private:
    static int handIndex(XrHandEXT hand);

    PFN_xrCreateHandTrackerEXT createTracker_;
    PFN_xrDestroyHandTrackerEXT destroyTracker_;
    PFN_xrLocateHandJointsEXT locateJoints_;
    XrHandTrackerEXT trackers_[2];
    XrHandJointLocationEXT jointStorage_[2][XR_HAND_JOINT_COUNT_EXT];
    XrHandJointLocationsEXT locations_[2];
    XrHandTrackingDataSourceStateEXT sourceStates_[2];
    bool active_[2];
    XrResult lastResult_;
};
