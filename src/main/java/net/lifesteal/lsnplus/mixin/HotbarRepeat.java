package net.lifesteal.lsnplus.mixin;

public interface HotbarRepeat {
    void lsnplus$continueThroughSpace();
    void lsnplus$coalesceRepeat();
    void lsnplus$clearRepeat();
    boolean lsnplus$hasPhysicalPress();
    void lsnplus$returnAfterTap(boolean alreadyPressed);
}
