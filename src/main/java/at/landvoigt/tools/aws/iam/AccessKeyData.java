package at.landvoigt.tools.aws.iam;

import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

@Getter
@Builder
@ToString
@EqualsAndHashCode
public class AccessKeyData {
    private String accountId;
    private String accessKeyId;
    private String userName;
    private String status;
    private String creationDate;
}
