package com.iot.admin.org;

import com.iot.admin.common.AppException;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** 机构编码规则：一级 6 位，每级 +2 位，三级，总长不超过 10（6-2-2）。 */
public final class OrgCode {

    public static final int ROOT_CODE_LENGTH = 6;
    public static final int STEP = 2;
    public static final int MAX_LEVEL = 3;
    public static final int MAX_CODE_LENGTH = ROOT_CODE_LENGTH + STEP * (MAX_LEVEL - 1);

    private static final Pattern CODE_PATTERN = Pattern.compile("^\\d{6}(\\d{2}){0,2}$");

    private OrgCode() {
    }

    /** 校验编码格式与层级；不校验唯一性/父级存在性。 */
    public static void validate(String code) {
        if (code == null || !CODE_PATTERN.matcher(code).matches()) {
            throw AppException.badRequest("org code must be 6-10 digits in 6-2-2 pattern: " + code);
        }
        if (code.length() > MAX_CODE_LENGTH) {
            throw AppException.badRequest("org code exceeds max depth " + MAX_LEVEL + ": " + code);
        }
    }

    /** 由编码推导层级（1-3）。 */
    public static int levelOf(String code) {
        validate(code);
        return (code.length() - ROOT_CODE_LENGTH) / STEP + 1;
    }

    /** 由编码推导父编码；一级返回 null。 */
    public static String parentCodeOf(String code) {
        validate(code);
        if (code.length() == ROOT_CODE_LENGTH) {
            return null;
        }
        return code.substring(0, code.length() - STEP);
    }

    /** 机构编码前缀，按继承顺序由短到长（6/8/10 位）。 */
    public static List<String> prefixes(String code) {
        List<String> result = new ArrayList<String>();
        if (code == null || code.length() < ROOT_CODE_LENGTH) {
            return result;
        }
        int end = Math.min(code.length(), MAX_CODE_LENGTH);
        for (int len = ROOT_CODE_LENGTH; len <= end; len += STEP) {
            result.add(code.substring(0, len));
        }
        return result;
    }
}
