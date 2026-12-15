package cn.jualn.miniapp.module.article.web.management;

import cn.jualn.miniapp.common.web.StrictJsonFields;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import java.io.IOException;
import java.util.Set;

@JsonDeserialize(using=ArticleUnpublishRequest.Json.class)
public record ArticleUnpublishRequest(String mode,String reason) {
    public static class Json extends JsonDeserializer<ArticleUnpublishRequest> {
        @Override public ArticleUnpublishRequest getNullValue(DeserializationContext context) {
            StrictJsonFields.invalid("#","Object required");return null;
        }
        @Override public ArticleUnpublishRequest deserialize(JsonParser parser,DeserializationContext context) throws IOException {
            JsonNode root=parser.getCodec().readTree(parser);if(!root.isObject()) StrictJsonFields.invalid("#","Object required");
            root.fieldNames().forEachRemaining(f->{if(!Set.of("mode","reason").contains(f)) StrictJsonFields.invalid("#/"+f,"Unknown field");});
            String mode="NORMAL",reason=null;
            if(root.has("mode")) {if(!root.path("mode").isTextual() || !Set.of("NORMAL","SAFETY").contains(root.path("mode").textValue())) StrictJsonFields.invalid("#/mode","Use NORMAL or SAFETY");mode=root.path("mode").textValue();}
            if(root.has("reason")) {var n=root.path("reason");if(!n.isTextual() || n.textValue().isBlank() || n.textValue().codePointCount(0,n.textValue().length())>1000) StrictJsonFields.invalid("#/reason","Nonblank reason required");reason=n.textValue();}
            if("SAFETY".equals(mode) && reason==null) StrictJsonFields.invalid("#/reason","Safety reason required");
            return new ArticleUnpublishRequest(mode,reason);
        }
    }
}
