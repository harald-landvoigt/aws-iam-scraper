package at.landvoigt.tools.aws;

import at.landvoigt.tools.aws.iam.AccessKeyData;
import at.landvoigt.tools.aws.iam.IamService;
import at.landvoigt.tools.aws.organization.OrganizationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApplicationTest {

    private static final String HEADER = "AccountId,UserName,AccessKeyId,Status,CreationDate\r\n";

    @Mock
    private OrganizationService organizationService;

    @Mock
    private IamService iamService;

    private Application application;

    @BeforeEach
    void setUp() {
        application = spy(new Application());
        application.organizationService = organizationService;
        application.iamService = iamService;
    }

    @Test
    void runFetchesAccountsAndKeysFormatsCsvAndReturnsZero() throws IOException {
        final List<String> accounts = List.of("111111111111", "222222222222");
        final List<AccessKeyData> keys = List.of(
                AccessKeyData.builder()
                        .accountId("111111111111")
                        .userName("alice")
                        .accessKeyId("TESTKEY000000000001")
                        .status("Active")
                        .creationDate("2025-01-15T10:30:00Z")
                        .build());
        when(organizationService.findAllAccounts()).thenReturn(accounts);
        when(iamService.findAccessKeyData(accounts)).thenReturn(keys);

        final int exitCode = application.run();

        assertEquals(0, exitCode);
        verify(organizationService).findAllAccounts();
        verify(iamService).findAccessKeyData(accounts);
        verify(application).formatCsv(keys);
    }

    @Test
    void formatCsvWritesHeaderAndOrderedRows() throws IOException {
        final List<AccessKeyData> keys = List.of(
                AccessKeyData.builder()
                        .accountId("111111111111")
                        .userName("alice")
                        .accessKeyId("TESTKEY000000000001")
                        .status("Active")
                        .creationDate("2025-01-15T10:30:00Z")
                        .build(),
                AccessKeyData.builder()
                        .accountId("222222222222")
                        .userName("bob")
                        .accessKeyId("TESTKEY000000000002")
                        .status("Inactive")
                        .creationDate("2025-02-20T12:00:00Z")
                        .build());

        final String csv = application.formatCsv(keys);

        assertEquals(
                HEADER
                        + "111111111111,alice,TESTKEY000000000001,Active,2025-01-15T10:30:00Z\r\n"
                        + "222222222222,bob,TESTKEY000000000002,Inactive,2025-02-20T12:00:00Z\r\n",
                csv);
    }

    @Test
    void formatCsvEmptyCollectionWritesOnlyHeader() throws IOException {
        final String csv = application.formatCsv(List.of());

        assertEquals(HEADER, csv);
    }

    @Test
    void formatCsvEscapesCommasAndQuotes() throws IOException {
        final List<AccessKeyData> keys = List.of(
                AccessKeyData.builder()
                        .accountId("111111111111")
                        .userName("alice, \"admin\"")
                        .accessKeyId("TESTKEY000000000001")
                        .status("Active")
                        .creationDate("2025-01-15T10:30:00Z")
                        .build());

        final String csv = application.formatCsv(keys);

        assertEquals(
                HEADER
                        + "111111111111,\"alice, \"\"admin\"\"\",TESTKEY000000000001,Active,2025-01-15T10:30:00Z\r\n",
                csv);
    }
}
