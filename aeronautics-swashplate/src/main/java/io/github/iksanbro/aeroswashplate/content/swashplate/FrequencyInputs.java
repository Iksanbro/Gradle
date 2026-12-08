package io.github.iksanbro.aeroswashplate.content.swashplate;

import io.github.iksanbro.aeroswashplate.foundation.RingLinkBehaviour;

import java.util.List;

/**
 * A block entity with wireless redstone inputs (frequency slots) on its faces.
 */
public interface FrequencyInputs {
    /**
     * @return the receivers; a receiver whose slots have no fixed side shows them on every side face
     */
    List<RingLinkBehaviour> frequencyInputs();
}
