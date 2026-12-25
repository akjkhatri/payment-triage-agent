package io.github.akjkhatri.paymenttriage.agent;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.ResponseCodes;
import io.github.akjkhatri.paymenttriage.payment.SimilarFailures;
import io.github.akjkhatri.paymenttriage.payment.TransactionRepository;
import io.github.akjkhatri.paymenttriage.payment.TransactionStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TransactionToolsTest {

    private static final PaymentTransaction DECLINED = new PaymentTransaction("TX-1", new BigDecimal("10.00"), "GBP",
            TransactionStatus.DECLINED, "51", "411111******1111", "Test Bank", "Test Shop", null,
            Instant.parse("2026-12-01T09:00:00Z"));

    private final TransactionRepository repository = mock(TransactionRepository.class);

    private final TransactionTools tools = new TransactionTools(repository);

    @ParameterizedTest
    @ValueSource(strings = {"TX-1", "tx-1", "  TX-1 "})
    void findsATransactionHoweverTheIdIsTyped(String id) {
        when(repository.findById("TX-1")).thenReturn(Optional.of(DECLINED));

        TransactionTools.LookupResult result = tools.getTransaction(id);

        assertThat(result.found()).isTrue();
        assertThat(result.transaction()).isEqualTo(PaymentFacts.of(DECLINED));
        assertThat(result.responseCodeExplanation().meaning()).isEqualTo("Insufficient funds");
    }

    @Test
    void givesTheModelAnAmountAndCardItCannotMisread() {
        PaymentTransaction large = new PaymentTransaction("TX-1", new BigDecimal("2500.00"), "USD",
                TransactionStatus.DECLINED, "61", "411111******1234", "Test Bank", "Test Shop", null,
                Instant.parse("2026-12-01T09:00:00Z"));

        assertThat(PaymentFacts.of(large).amount()).isEqualTo("2,500.00 USD");
        assertThat(PaymentFacts.of(large).cardEndsWith()).isEqualTo("1234");
    }

    @Test
    void saysSoWhenThereIsNoSuchTransaction() {
        when(repository.findById("TX-9")).thenReturn(Optional.empty());

        assertThat(tools.getTransaction("TX-9")).isEqualTo(new TransactionTools.LookupResult(false, null, null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void treatsAMissingIdAsNotFound(String id) {
        when(repository.findById(anyString())).thenReturn(Optional.empty());

        assertThat(tools.getTransaction(id).found()).isFalse();
    }

    @Test
    void findsSimilarFailures() {
        SimilarFailures similar = new SimilarFailures(0, 0, List.of());
        when(repository.findById("TX-1")).thenReturn(Optional.of(DECLINED));
        when(repository.findSimilarFailures(DECLINED, TransactionTools.SIMILAR_WINDOW)).thenReturn(similar);

        TransactionTools.SimilarResult result = tools.findSimilarFailures("tx-1");

        assertThat(result.found()).isTrue();
        assertThat(result.responseCodeExplanation().meaning()).isEqualTo("Insufficient funds");
        assertThat(result.similarFailures()).isEqualTo(similar);
    }

    @Test
    void doesNotCompareAnApprovedPaymentWithFailures() {
        PaymentTransaction approved = new PaymentTransaction("TX-2", new BigDecimal("10.00"), "GBP",
                TransactionStatus.APPROVED, "00", "411111******1111", "Test Bank", "Test Shop", null,
                Instant.parse("2026-12-01T09:00:00Z"));
        when(repository.findById("TX-2")).thenReturn(Optional.of(approved));

        TransactionTools.SimilarResult result = tools.findSimilarFailures("TX-2");

        assertThat(result.status()).isEqualTo(TransactionStatus.APPROVED);
        assertThat(result.similarFailures()).isNull();
        verify(repository, never()).findSimilarFailures(any(), any());
    }

    @Test
    void saysSoWhenThereIsNoTransactionToCompare() {
        when(repository.findById("TX-9")).thenReturn(Optional.empty());

        assertThat(tools.findSimilarFailures("TX-9").found()).isFalse();
    }

    @Test
    void explainsAResponseCode() {
        assertThat(tools.explainResponseCode(" 91 ")).isEqualTo(new TransactionTools.CodeResult(
                "91", true, ResponseCodes.explain("91").orElseThrow()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"ZZ", "511"})
    void saysSoWhenAResponseCodeIsNotKnown(String code) {
        TransactionTools.CodeResult result = tools.explainResponseCode(code);

        assertThat(result.known()).isFalse();
        assertThat(result.explanation()).isNull();
    }
}
