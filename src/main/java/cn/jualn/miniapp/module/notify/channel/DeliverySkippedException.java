package cn.jualn.miniapp.module.notify.channel;

/** A local decision made before the first provider call. */
public class DeliverySkippedException extends RuntimeException {
    public enum Reason {
        IDENTITY_REQUIRED("identity_required"),
        SUBSCRIPTION_UNAVAILABLE("subscription_unavailable");

        private final String storageCode;

        Reason(String storageCode) {
            this.storageCode = storageCode;
        }

        public String storageCode() {
            return storageCode;
        }
    }

    private final Reason reason;

    public DeliverySkippedException(Reason reason) {
        super("Current notification sending eligibility was lost");
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
