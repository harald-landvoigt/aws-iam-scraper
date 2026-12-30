package at.landvoigt.tools.aws.organization;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.organizations.OrganizationsClient;
import software.amazon.awssdk.services.organizations.model.Account;
import software.amazon.awssdk.services.organizations.model.ListAccountsRequest;
import software.amazon.awssdk.services.organizations.model.ListAccountsResponse;
import software.amazon.awssdk.services.organizations.model.OrganizationsException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class OrganizationServiceTest {

    private static final String ROLE_ARN_TEMPLATE =
            "arn:aws:iam::ORG_ACCOUNT_ID:role/IamScraper-OrganizationAccountsReaderRole";
    private static final String ORG_ACCOUNT_ID = "111111111111";
    private static final String EXPECTED_ROLE_ARN =
            "arn:aws:iam::111111111111:role/IamScraper-OrganizationAccountsReaderRole";

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "1234", "12345678901", "1234567890123", "12345678901a", "abcdefghijkl"})
    void invalidAccountIdShouldThrowException(final String invalidAccountId) {
        assertThrows(IllegalArgumentException.class,
                () -> new OrganizationService(ROLE_ARN_TEMPLATE, invalidAccountId));
    }

    @Test
    void validAccountId() {
        final OrganizationService organizationService = new OrganizationService(ROLE_ARN_TEMPLATE, ORG_ACCOUNT_ID);
        assertEquals(EXPECTED_ROLE_ARN, organizationService.getOrganizationReaderRoleArn());
    }

    @Test
    void findAllAccountsSinglePage() {
        final OrganizationsClient organizationsClient = mock(OrganizationsClient.class);
        final TestableOrganizationService service = new TestableOrganizationService(organizationsClient);
        when(organizationsClient.listAccounts(any(ListAccountsRequest.class)))
                .thenReturn(ListAccountsResponse.builder()
                        .accounts(
                                Account.builder().id("111111111111").build(),
                                Account.builder().id("222222222222").build())
                        .nextToken(null)
                        .build());

        final Collection<String> accounts = service.findAllAccounts();

        assertEquals(List.of("111111111111", "222222222222"), accounts);
        assertEquals(List.of(EXPECTED_ROLE_ARN), service.requestedRoleArns);
        verify(organizationsClient).listAccounts(ListAccountsRequest.builder().nextToken(null).build());
        verify(organizationsClient).close();
    }

    @Test
    void findAllAccountsMultiplePages() {
        final OrganizationsClient organizationsClient = mock(OrganizationsClient.class);
        final TestableOrganizationService service = new TestableOrganizationService(organizationsClient);
        when(organizationsClient.listAccounts(any(ListAccountsRequest.class)))
                .thenReturn(
                        ListAccountsResponse.builder()
                                .accounts(Account.builder().id("111111111111").build())
                                .nextToken("token-2")
                                .build(),
                        ListAccountsResponse.builder()
                                .accounts(Account.builder().id("222222222222").build())
                                .nextToken("token-3")
                                .build(),
                        ListAccountsResponse.builder()
                                .accounts(Account.builder().id("333333333333").build())
                                .nextToken(null)
                                .build());

        final Collection<String> accounts = service.findAllAccounts();

        assertEquals(List.of("111111111111", "222222222222", "333333333333"), accounts);
        final ArgumentCaptor<ListAccountsRequest> captor = ArgumentCaptor.forClass(ListAccountsRequest.class);
        verify(organizationsClient, times(3)).listAccounts(captor.capture());
        final List<String> tokens = captor.getAllValues().stream()
                .map(ListAccountsRequest::nextToken)
                .toList();
        final List<String> expectedTokens = new ArrayList<>();
        expectedTokens.add(null);
        expectedTokens.add("token-2");
        expectedTokens.add("token-3");
        assertEquals(expectedTokens, tokens);
        verify(organizationsClient).close();
    }

    @Test
    void findAllAccountsEmptyList() {
        final OrganizationsClient organizationsClient = mock(OrganizationsClient.class);
        final TestableOrganizationService service = new TestableOrganizationService(organizationsClient);
        when(organizationsClient.listAccounts(any(ListAccountsRequest.class)))
                .thenReturn(ListAccountsResponse.builder()
                        .accounts(List.of())
                        .nextToken(null)
                        .build());

        final Collection<String> accounts = service.findAllAccounts();

        assertTrue(accounts.isEmpty());
        verify(organizationsClient).close();
    }

    @Test
    void findAllAccountsClosesClientOnException() {
        final OrganizationsClient organizationsClient = mock(OrganizationsClient.class);
        final TestableOrganizationService service = new TestableOrganizationService(organizationsClient);
        when(organizationsClient.listAccounts(any(ListAccountsRequest.class)))
                .thenThrow(OrganizationsException.builder().message("Access denied").build());

        assertThrows(OrganizationsException.class, service::findAllAccounts);
        verify(organizationsClient).close();
    }

    private static final class TestableOrganizationService extends OrganizationService {
        private final OrganizationsClient organizationsClient;
        private final List<String> requestedRoleArns = new ArrayList<>();

        private TestableOrganizationService(final OrganizationsClient organizationsClient) {
            super(ROLE_ARN_TEMPLATE, ORG_ACCOUNT_ID);
            this.organizationsClient = organizationsClient;
        }

        @Override
        OrganizationsClient createClient(final String organizationReaderRoleArn) {
            requestedRoleArns.add(organizationReaderRoleArn);
            return organizationsClient;
        }
    }
}
