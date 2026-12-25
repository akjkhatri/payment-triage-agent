package io.github.akjkhatri.paymenttriage.reversal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import io.github.akjkhatri.paymenttriage.SecurityConfiguration;
import io.github.akjkhatri.paymenttriage.payment.PaymentTransaction;
import io.github.akjkhatri.paymenttriage.payment.TransactionStatus;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService.DecisionOutcome;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService.DecisionResult;
import io.github.akjkhatri.paymenttriage.reversal.ReversalService.WaitingRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ReversalController.class)
@Import(SecurityConfiguration.class)
class ReversalControllerTest {

    private static final UUID ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private static final String APPROVE = "{\"decision\": \"APPROVE\"}";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ReversalService reversals;

    @Test
    void anApproverSeesTheWaitingRequests() throws Exception {
        when(reversals.waiting()).thenReturn(List.of(new WaitingRequest(request(), payment(), null)));

        mvc.perform(get("/api/reversals").with(httpBasic("approver", "approver")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].request.reason").value("Timed out"))
                .andExpect(jsonPath("$[0].payment.amount").value(980.00));
    }

    @Test
    void passesTheLoggedInUserToTheService() throws Exception {
        when(reversals.approve(ID, "approver")).thenReturn(new DecisionResult(DecisionOutcome.DONE, request(), "Done"));

        mvc.perform(decision(APPROVE).with(httpBasic("approver", "approver"))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({"NOT_FOUND, 404", "OWN_REQUEST, 403", "NOT_ALLOWED, 409"})
    void explainsWhyADecisionWasNotPossible(DecisionOutcome outcome, int httpStatus) throws Exception {
        when(reversals.approve(ID, "approver")).thenReturn(new DecisionResult(outcome, null, "The reason"));

        mvc.perform(decision(APPROVE).with(httpBasic("approver", "approver")))
                .andExpect(status().is(httpStatus))
                .andExpect(jsonPath("$.detail").value("The reason"));
    }

    @Test
    void anOperatorCannotSeeOrDecide() throws Exception {
        mvc.perform(get("/api/reversals").with(httpBasic("operator", "operator"))).andExpect(status().isForbidden());
        mvc.perform(decision(APPROVE).with(httpBasic("operator", "operator"))).andExpect(status().isForbidden());

        verifyNoInteractions(reversals);
    }

    @Test
    void aLoginIsRequired() throws Exception {
        mvc.perform(decision(APPROVE)).andExpect(status().isUnauthorized());
        mvc.perform(decision(APPROVE).with(httpBasic("approver", "wrong"))).andExpect(status().isUnauthorized());

        verifyNoInteractions(reversals);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"decision\": \"MAYBE\"}", "not json"})
    void rejectsAnUnclearDecision(String body) throws Exception {
        mvc.perform(decision(body).with(httpBasic("approver", "approver"))).andExpect(status().isBadRequest());

        verifyNoInteractions(reversals);
    }

    @Test
    void acceptsOnlyJsonSoAnotherWebsiteCannotSubmitAForm() throws Exception {
        mvc.perform(decision(APPROVE).contentType(MediaType.TEXT_PLAIN).with(httpBasic("approver", "approver")))
                .andExpect(status().isUnsupportedMediaType());

        verifyNoInteractions(reversals);
    }

    private static MockHttpServletRequestBuilder decision(String body) {
        return post("/api/reversals/{id}/decision", ID).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static PaymentTransaction payment() {
        return new PaymentTransaction("TX-1003", new BigDecimal("980.00"), "GBP", TransactionStatus.TIMED_OUT, "68",
                "411111******1111", "Test Bank", "Test Shop", null, Instant.parse("2026-12-01T09:00:00Z"));
    }

    private static ReversalRequest request() {
        Instant now = Instant.parse("2026-12-01T09:00:00Z");
        return new ReversalRequest(ID, "TX-1003", "Timed out", ReversalRequest.Status.PENDING, "operator", now,
                now.plusSeconds(60), null, null);
    }
}
