package net.lifesteal.lsnplus.client;

/**
 * Runtime bridge implemented by the hotbar KeyMapping mixin.
 *
 * This interface deliberately lives outside the mixin package: code outside
 * Mixin must not load classes from a package owned by a mixin configuration.
 */
public interface HotbarRepeat {
    void lsnplus$continueThroughSpace();
    void lsnplus$coalesceRepeat();
    void lsnplus$clearRepeat();
    boolean lsnplus$hasPhysicalPress();
    void lsnplus$returnAfterTap(boolean alreadyPressed);
}
