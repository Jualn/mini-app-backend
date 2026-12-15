package cn.jualn.miniapp.common.web;

import cn.jualn.miniapp.common.exception.ContractProblemException;

/** Opaque HTTP IDs whose currently unallocated representation must behave as a missing resource. */
public final class ResourceLookupIds {
    private ResourceLookupIds() {}

    public static long path(String value) {
        return lookup(value, "path");
    }

    public static Long optionalQuery(String value) {
        return value == null ? null : lookup(value, "query");
    }

    private static long lookup(String value, String in) {
        if (value == null || value.isEmpty() || value.codePointCount(0, value.length()) > 128) {
            throw ContractProblemException.validation(new ContractProblemException.Violation(
                    in, "#", "INVALID_VALUE", "Invalid resource ID length"));
        }
        try {
            return value.matches("[1-9][0-9]*") ? Long.parseLong(value) : 0;
        } catch (NumberFormatException unallocated) {
            return 0;
        }
    }
}
