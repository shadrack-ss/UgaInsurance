package ug.ugainsurance.notifications;

/** The gateway refused or could not be reached. The message never includes the SMS text. */
public class SmsSendException extends RuntimeException {

    public SmsSendException(String reason) {
        super(reason);
    }

    public SmsSendException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
