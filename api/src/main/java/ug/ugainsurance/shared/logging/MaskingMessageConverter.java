package ug.ugainsurance.shared.logging;

import ch.qos.logback.classic.pattern.MessageConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.util.regex.Pattern;

/**
 * Masks personal data in every log message (SDD 6.4): Ugandan phone numbers keep only their
 * last three digits, and National ID numbers are replaced. Used as {@code %maskedMsg} in
 * logback-spring.xml.
 *
 * Names cannot be recognised in free text, so code must never log a client's name; log the
 * client id instead.
 */
public class MaskingMessageConverter extends MessageConverter {

    // +256 772 123 456, 256772123456, 0772123456, 0772-123-456
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(?:\\+?256|0)[ -]?7\\d(?:[ -]?\\d){4}[ -]?(\\d{3})(?!\\d)");
    // NIRA National ID Number: CM or CF followed by 12 letters or digits
    private static final Pattern NATIONAL_ID = Pattern.compile("\\bC[MF][A-Z0-9]{12}\\b", Pattern.CASE_INSENSITIVE);

    @Override
    public String convert(ILoggingEvent event) {
        return mask(super.convert(event));
    }

    public static String mask(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }
        String masked = PHONE.matcher(message).replaceAll("[phone ***$1]");
        return NATIONAL_ID.matcher(masked).replaceAll("[id]");
    }
}
