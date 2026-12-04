package com.vidzai.procurement.service.workflow;

import com.vidzai.procurement.entity.PurchaseOrder;
import com.vidzai.procurement.entity.enums.POStatus;
import com.vidzai.procurement.exception.BusinessRuleException;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Centralized state machine governing valid lifecycle transitions for {@link PurchaseOrder}.
 */
@Component
public class PurchaseOrderStateMachine {

    public enum POTrigger {
        ISSUE,
        ACKNOWLEDGE,
        RECEIVE_PARTIAL,
        RECEIVE_COMPLETE,
        CLOSE,
        CANCEL
    }

    private static final Map<POStatus, Map<POTrigger, POStatus>> TRANSITIONS = buildTransitions();

    private static Map<POStatus, Map<POTrigger, POStatus>> buildTransitions() {
        EnumMap<POStatus, Map<POTrigger, POStatus>> map = new EnumMap<>(POStatus.class);

        map.put(POStatus.DRAFT, Map.of(
                POTrigger.ISSUE, POStatus.ISSUED,
                POTrigger.CANCEL, POStatus.CANCELLED
        ));
        map.put(POStatus.ISSUED, Map.of(
                POTrigger.ACKNOWLEDGE, POStatus.ACKNOWLEDGED,
                POTrigger.RECEIVE_PARTIAL, POStatus.PARTIALLY_RECEIVED,
                POTrigger.RECEIVE_COMPLETE, POStatus.RECEIVED,
                POTrigger.CANCEL, POStatus.CANCELLED
        ));
        map.put(POStatus.ACKNOWLEDGED, Map.of(
                POTrigger.RECEIVE_PARTIAL, POStatus.PARTIALLY_RECEIVED,
                POTrigger.RECEIVE_COMPLETE, POStatus.RECEIVED,
                POTrigger.CANCEL, POStatus.CANCELLED
        ));
        map.put(POStatus.PARTIALLY_RECEIVED, Map.of(
                POTrigger.RECEIVE_PARTIAL, POStatus.PARTIALLY_RECEIVED,
                POTrigger.RECEIVE_COMPLETE, POStatus.RECEIVED
        ));
        map.put(POStatus.RECEIVED, Map.of(
                POTrigger.CLOSE, POStatus.CLOSED
        ));
        map.put(POStatus.CLOSED, Map.of());
        map.put(POStatus.CANCELLED, Map.of());

        return Map.copyOf(map);
    }

    /**
     * Returns whether the given trigger is permitted from {@code current} status.
     */
    public boolean canTransition(POStatus current, POTrigger trigger) {
        return TRANSITIONS.getOrDefault(current, Map.of()).containsKey(trigger);
    }

    /**
     * Applies {@code trigger} to {@code purchaseOrder}, throwing {@link BusinessRuleException}
     * if the transition is not permitted.
     */
    public POStatus transition(PurchaseOrder purchaseOrder, POTrigger trigger) {
        POStatus current = purchaseOrder.getStatus();
        POStatus next = TRANSITIONS.getOrDefault(current, Map.of()).get(trigger);
        if (next == null) {
            throw new BusinessRuleException(
                    "Invalid purchase order transition: cannot apply " + trigger + " from status " + current);
        }
        purchaseOrder.setStatus(next);
        return next;
    }
}
