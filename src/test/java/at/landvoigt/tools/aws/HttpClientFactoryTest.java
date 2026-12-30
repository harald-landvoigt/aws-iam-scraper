package at.landvoigt.tools.aws;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.http.SdkHttpClient;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class HttpClientFactoryTest {

    @Test
    void createReturnsSameNonNullSingletonInstance() {
        final HttpClientFactory factory = new HttpClientFactory();
        final SdkHttpClient first = factory.create();
        try {
            final SdkHttpClient second = factory.create();
            assertNotNull(first);
            assertSame(first, second);
        } finally {
            if (first != null) {
                first.close();
            }
        }
    }
}
