package io.github.iksanbro.aeroswashplate.foundation;

import java.util.List;

/**
 * A block entity with wireless redstone inputs on its faces: frequency slots, handled by {@link FrequencySlots}.
 */
public interface FrequencyInputs {
    /**
     * @return the receivers; the slots of a receiver know which faces they are on
     */
    List<RingLinkBehaviour> frequencyInputs();
}
