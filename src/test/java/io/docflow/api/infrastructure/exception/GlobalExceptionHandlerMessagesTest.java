package io.docflow.api.infrastructure.exception;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;

/** What the error handler tells the caller and the log, beyond the shape ErrorResponseContractTest pins. */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerMessagesTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void anUnexpectedErrorPromisesNothingTheAppDoesNotDo() {
        ErrorResponse body = handler.handleAllUncaughtErrors(new IllegalStateException("boom")).getBody();

        // Nothing in the app notifies anyone; the error is in the log.
        assertThat(body.message()).isEqualTo("An unexpected error occurred.");
    }

    @Test
    void billingThatIsNotSetUpIsAWarningNotAnError(CapturedOutput output) {
        handler.handleBillingException(BillingException.notConfigured());

        assertThat(output).contains("WARN").contains("Stripe billing is not configured");
        assertThat(output).doesNotContain("ERROR");
    }
}
