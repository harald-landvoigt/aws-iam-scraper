package at.landvoigt.tools.aws;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.services.sts.auth.StsAssumeRoleCredentialsProvider;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CredentialProviderFactoryTest {

    private static final String AWS_REGION_PROPERTY = "aws.region";
    private static final String ROLE_ARN = "arn:aws:iam::111111111111:role/IamScraper-IamUserReaderRole";

    @Mock
    private HttpClientFactory httpClientFactory;

    @Mock
    private SdkHttpClient sdkHttpClient;

    private String previousRegion;

    @BeforeEach
    void setUp() {
        previousRegion = System.getProperty(AWS_REGION_PROPERTY);
        System.setProperty(AWS_REGION_PROPERTY, "us-east-1");
    }

    @AfterEach
    void tearDown() {
        if (previousRegion == null) {
            System.clearProperty(AWS_REGION_PROPERTY);
        } else {
            System.setProperty(AWS_REGION_PROPERTY, previousRegion);
        }
    }

    @Test
    void getCredentialsUsesHttpClientFactoryAndReturnsStsAssumeRoleProvider() {
        when(httpClientFactory.create()).thenReturn(sdkHttpClient);
        final CredentialProviderFactory factory = new CredentialProviderFactory();
        factory.httpClientFactory = httpClientFactory;

        final AwsCredentialsProvider provider = factory.getCredentials(ROLE_ARN);
        assertNotNull(provider);
        final StsAssumeRoleCredentialsProvider stsProvider =
                assertInstanceOf(StsAssumeRoleCredentialsProvider.class, provider);
        try (stsProvider) {
            verify(httpClientFactory).create();
        }
    }
}
