package cn.jualn.miniapp.module.content.service.governance;

import java.util.Arrays;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum AdminContentAction {
    PIN("pin"),
    UNPIN("unpin"),
    FEATURE("feature"),
    UNFEATURE("unfeature"),
    TAKE_DOWN("take-down"),
    RESTORE("restore");

    private final String code;

    public static AdminContentAction fromCode(String code) {
        return Arrays.stream(values())
                .filter(item -> item.code.equals(code))
                .findFirst()
                .orElse(null);
    }
}
