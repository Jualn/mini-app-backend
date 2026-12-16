package cn.jualn.miniapp.module.search.model;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import org.springframework.util.StringUtils;

/** Both search paths strip boolean operators, but only the indexed path revalidates the result. */
public record SearchKeyword(String value) {
    public SearchKeyword {
        if (value != null) value = value.replaceAll("[+\\-><()~*\"@]", " ").trim();
    }

    public String requireText() {
        if (!StringUtils.hasText(value)) throw ContractProblemException.badRequest("keyword 不能为空");
        return value;
    }
}
