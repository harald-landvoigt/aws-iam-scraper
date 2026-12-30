package at.landvoigt.tools.aws.iam;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.iam.IamClient;
import software.amazon.awssdk.services.iam.model.AccessKeyMetadata;
import software.amazon.awssdk.services.iam.model.IamException;
import software.amazon.awssdk.services.iam.model.ListAccessKeysRequest;
import software.amazon.awssdk.services.iam.model.ListAccessKeysResponse;
import software.amazon.awssdk.services.iam.model.ListUsersRequest;
import software.amazon.awssdk.services.iam.model.ListUsersResponse;
import software.amazon.awssdk.services.iam.model.StatusType;
import software.amazon.awssdk.services.iam.model.User;
import software.amazon.awssdk.services.sts.model.StsException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class IamServiceTest {

    private static final String ROLE_ARN_TEMPLATE = "arn:aws:iam::ACCOUNT:role/IamScraper-IamUserReaderRole";
    private static final String ACCOUNT_1 = "111111111111";
    private static final String ACCOUNT_2 = "222222222222";
    private static final String ROLE_ARN_1 = "arn:aws:iam::111111111111:role/IamScraper-IamUserReaderRole";
    private static final String ROLE_ARN_2 = "arn:aws:iam::222222222222:role/IamScraper-IamUserReaderRole";
    private static final Instant CREATED_AT = Instant.parse("2025-01-15T10:30:00Z");

    @Test
    void mapsUserAndAccessKeyFields() {
        final IamClient iamClient = mock(IamClient.class);
        when(iamClient.listUsers(any(ListUsersRequest.class)))
                .thenReturn(ListUsersResponse.builder()
                        .users(User.builder().userName("alice").build())
                        .marker(null)
                        .build());
        when(iamClient.listAccessKeys(ListAccessKeysRequest.builder().userName("alice").build()))
                .thenReturn(ListAccessKeysResponse.builder()
                        .accessKeyMetadata(AccessKeyMetadata.builder()
                                .userName("alice")
                                .accessKeyId("TESTKEY000000000001")
                                .status(StatusType.ACTIVE)
                                .createDate(CREATED_AT)
                                .build())
                        .build());
        final TestableIamService iamService = new TestableIamService(roleArn -> iamClient);

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of(ACCOUNT_1));

        final AccessKeyData expected = AccessKeyData.builder()
                .accountId(ACCOUNT_1)
                .userName("alice")
                .accessKeyId("TESTKEY000000000001")
                .status("Active")
                .creationDate(CREATED_AT.toString())
                .build();
        assertEquals(List.of(expected), result);
        assertEquals(List.of(ROLE_ARN_1), iamService.requestedRoleArns);
        verify(iamClient).close();
    }

    @Test
    void handlesUsersWithZeroAccessKeys() {
        final IamClient iamClient = mock(IamClient.class);
        when(iamClient.listUsers(any(ListUsersRequest.class)))
                .thenReturn(ListUsersResponse.builder()
                        .users(User.builder().userName("bob").build())
                        .marker(null)
                        .build());
        when(iamClient.listAccessKeys(ListAccessKeysRequest.builder().userName("bob").build()))
                .thenReturn(ListAccessKeysResponse.builder()
                        .accessKeyMetadata(List.of())
                        .build());
        final TestableIamService iamService = new TestableIamService(roleArn -> iamClient);

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of(ACCOUNT_1));

        assertTrue(result.isEmpty());
        verify(iamClient).close();
    }

    @Test
    void paginatesListUsersUsingMarker() {
        final IamClient iamClient = mock(IamClient.class);
        when(iamClient.listUsers(any(ListUsersRequest.class)))
                .thenReturn(
                        ListUsersResponse.builder()
                                .users(User.builder().userName("user1").build())
                                .marker("marker-2")
                                .build(),
                        ListUsersResponse.builder()
                                .users(User.builder().userName("user2").build())
                                .marker("marker-3")
                                .build(),
                        ListUsersResponse.builder()
                                .users(User.builder().userName("user3").build())
                                .marker(null)
                                .build());
        stubSingleKey(iamClient, "user1", "TESTKEY000000000001");
        stubSingleKey(iamClient, "user2", "TESTKEY000000000002");
        stubSingleKey(iamClient, "user3", "TESTKEY000000000003");
        final TestableIamService iamService = new TestableIamService(roleArn -> iamClient);

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of(ACCOUNT_1));

        assertEquals(3, result.size());
        final ArgumentCaptor<ListUsersRequest> captor = ArgumentCaptor.forClass(ListUsersRequest.class);
        verify(iamClient, times(3)).listUsers(captor.capture());
        final List<String> markers = captor.getAllValues().stream()
                .map(ListUsersRequest::marker)
                .toList();
        final List<String> expectedMarkers = new ArrayList<>();
        expectedMarkers.add(null);
        expectedMarkers.add("marker-2");
        expectedMarkers.add("marker-3");
        assertEquals(expectedMarkers, markers);
        verify(iamClient).close();
    }

    @Test
    void replacesAccountPlaceholderAndAggregatesAcrossAccounts() {
        final IamClient client1 = mock(IamClient.class);
        final IamClient client2 = mock(IamClient.class);
        when(client1.listUsers(any(ListUsersRequest.class)))
                .thenReturn(ListUsersResponse.builder()
                        .users(User.builder().userName("alice").build())
                        .marker(null)
                        .build());
        when(client2.listUsers(any(ListUsersRequest.class)))
                .thenReturn(ListUsersResponse.builder()
                        .users(User.builder().userName("charlie").build())
                        .marker(null)
                        .build());
        stubSingleKey(client1, "alice", "TESTKEY000000000001");
        stubSingleKey(client2, "charlie", "TESTKEY000000000002");

        final Map<String, IamClient> clientsByArn = Map.of(
                ROLE_ARN_1, client1,
                ROLE_ARN_2, client2);
        final TestableIamService iamService = new TestableIamService(clientsByArn::get);

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of(ACCOUNT_1, ACCOUNT_2));

        assertEquals(Set.of(ROLE_ARN_1, ROLE_ARN_2), Set.copyOf(iamService.requestedRoleArns));
        assertEquals(Set.of(
                AccessKeyData.builder()
                        .accountId(ACCOUNT_1)
                        .userName("alice")
                        .accessKeyId("TESTKEY000000000001")
                        .status("Active")
                        .creationDate(CREATED_AT.toString())
                        .build(),
                AccessKeyData.builder()
                        .accountId(ACCOUNT_2)
                        .userName("charlie")
                        .accessKeyId("TESTKEY000000000002")
                        .status("Active")
                        .creationDate(CREATED_AT.toString())
                        .build()),
                Set.copyOf(result));
        verify(client1).close();
        verify(client2).close();
    }

    @Test
    void returnsEmptyWithoutCreatingClientsWhenNoAccounts() {
        final TestableIamService iamService = new TestableIamService(
                roleArn -> {
                    throw new AssertionError("createClient should not be called");
                });

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of());

        assertTrue(result.isEmpty());
        assertTrue(iamService.requestedRoleArns.isEmpty());
    }

    @Test
    void isolatesIamExceptionAndClosesFailingClient() {
        final IamClient failingClient = mock(IamClient.class);
        final IamClient healthyClient = mock(IamClient.class);
        when(failingClient.listUsers(any(ListUsersRequest.class)))
                .thenThrow(IamException.builder().message("Access denied").build());
        when(healthyClient.listUsers(any(ListUsersRequest.class)))
                .thenReturn(ListUsersResponse.builder()
                        .users(User.builder().userName("alice").build())
                        .marker(null)
                        .build());
        stubSingleKey(healthyClient, "alice", "TESTKEY000000000001");

        final Map<String, IamClient> clientsByArn = Map.of(
                ROLE_ARN_1, failingClient,
                ROLE_ARN_2, healthyClient);
        final TestableIamService iamService = new TestableIamService(clientsByArn::get);

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of(ACCOUNT_1, ACCOUNT_2));

        assertEquals(List.of(
                AccessKeyData.builder()
                        .accountId(ACCOUNT_2)
                        .userName("alice")
                        .accessKeyId("TESTKEY000000000001")
                        .status("Active")
                        .creationDate(CREATED_AT.toString())
                        .build()),
                result);
        verify(failingClient).close();
        verify(healthyClient).close();
    }

    @Test
    void isolatesStsExceptionDuringClientCreation() {
        final IamClient healthyClient = mock(IamClient.class);
        when(healthyClient.listUsers(any(ListUsersRequest.class)))
                .thenReturn(ListUsersResponse.builder()
                        .users(User.builder().userName("alice").build())
                        .marker(null)
                        .build());
        stubSingleKey(healthyClient, "alice", "TESTKEY000000000001");

        final TestableIamService iamService = new TestableIamService(roleArn -> {
            if (ROLE_ARN_1.equals(roleArn)) {
                throw StsException.builder().message("AssumeRole failed").build();
            }
            return healthyClient;
        });

        final Collection<AccessKeyData> result = iamService.findAccessKeyData(List.of(ACCOUNT_1, ACCOUNT_2));

        assertEquals(List.of(
                AccessKeyData.builder()
                        .accountId(ACCOUNT_2)
                        .userName("alice")
                        .accessKeyId("TESTKEY000000000001")
                        .status("Active")
                        .creationDate(CREATED_AT.toString())
                        .build()),
                result);
        verify(healthyClient).close();
    }

    private static void stubSingleKey(final IamClient iamClient, final String userName, final String keyId) {
        when(iamClient.listAccessKeys(ListAccessKeysRequest.builder().userName(userName).build()))
                .thenReturn(ListAccessKeysResponse.builder()
                        .accessKeyMetadata(AccessKeyMetadata.builder()
                                .userName(userName)
                                .accessKeyId(keyId)
                                .status(StatusType.ACTIVE)
                                .createDate(CREATED_AT)
                                .build())
                        .build());
    }

    private static final class TestableIamService extends IamService {
        private final Function<String, IamClient> clientFactory;
        private final List<String> requestedRoleArns = new CopyOnWriteArrayList<>();

        private TestableIamService(final Function<String, IamClient> clientFactory) {
            this.clientFactory = clientFactory;
            this.accountIamReaderRole = ROLE_ARN_TEMPLATE;
        }

        @Override
        IamClient createClient(final String accountIamReaderRole) {
            requestedRoleArns.add(accountIamReaderRole);
            return clientFactory.apply(accountIamReaderRole);
        }
    }
}
