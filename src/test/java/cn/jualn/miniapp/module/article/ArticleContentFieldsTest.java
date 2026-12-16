package cn.jualn.miniapp.module.article;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.module.article.service.content.ArticleContentFields;
import cn.jualn.miniapp.module.article.entity.Article;
import cn.jualn.miniapp.module.article.model.ArticleSource;
import cn.jualn.miniapp.module.article.service.content.ArticleStoredFields;
import cn.jualn.miniapp.module.article.web.ArticleRepresentations.SourceResponse;
import cn.jualn.miniapp.module.article.web.management.ArticleSaveRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ArticleContentFieldsTest {
 final ObjectMapper json=new ObjectMapper();
 String base="{\"title\":\"T\",\"summary\":\"\",\"categoryId\":null,\"publisherOrgId\":\"org\",\"body\":{\"format\":\"ARTICLE_RICH_TEXT\",\"version\":1,\"nodes\":[]}}";
 @Test void omissionClearingAndInvalidNullStayDistinct() throws Exception {
  var value=json.readTree(base);var old=ArticleSaveRequest.parse(value).command();assertNull(old.attachmentIds());assertFalse(old.sourcePresent());
  ((com.fasterxml.jackson.databind.node.ObjectNode)value).putArray("attachmentIds");((com.fasterxml.jackson.databind.node.ObjectNode)value).putNull("source");
  var clear=ArticleSaveRequest.parse(value).command();assertTrue(clear.attachmentIds().isEmpty());assertTrue(clear.sourcePresent());assertNull(clear.source());
  ((com.fasterxml.jackson.databind.node.ObjectNode)value).putNull("attachmentIds");assertThrows(ContractProblemException.class,()->ArticleSaveRequest.parse(value));
 }
 @Test void scenesSourceLinksAndFilesAreClosedVocabulary() throws Exception {
  for(String value:java.util.List.of("[\"UNKNOWN\"]","[\"E_SAFETY\",\"E_SAFETY\"]","null","{}")) assertThrows(ContractProblemException.class,()->ArticleContentFields.scenes(json.readTree(value)));
  for(String url:java.util.List.of("http://example.org/a","https://127.0.0.1/a","https://example.org:8080/a","https://user@example.org/a")) assertThrows(ContractProblemException.class,()->ArticleContentFields.source(json.createObjectNode().put("name","Source").put("url",url)));
  assertThrows(ContractProblemException.class,()->ArticleContentFields.files(json.readTree("[\"1\",\"1\"]")));
 }

 @Test void sourceRemainsStrictAndCannotBeCoercedOrExtended() throws Exception {
  for (String invalid : java.util.List.of("false", "{}", "{\"name\":7}", "{\"name\":\" \"}",
          "{\"name\":\"A\",\"url\":null}", "{\"name\":\"A\",\"extra\":1}")) {
   var value = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(base);
   value.set("source", json.readTree(invalid));
   assertThrows(ContractProblemException.class, () -> ArticleSaveRequest.parse(value));
  }
  assertThrows(ContractProblemException.class,
          () -> ArticleContentFields.validateSource(new ArticleSource("A", "http://example.org")));
 }

 @Test void attributionKeepsStoredAndSafetyInputOrderAndOmitsAbsentUrl() throws Exception {
  for (String document : java.util.List.of("{\"name\":\"A\"}",
          "{\"url\":\"https://example.org\",\"name\":\"A\"}",
          "{\"name\":\"A\",\"url\":\"https://example.org\"}")) {
   var value = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(base);
   value.set("source", json.readTree(document));
   var command = ArticleSaveRequest.parse(value).command();
   assertTrue(command.sourcePresent());
   assertEquals(document, command.source().fields().toString());
   var article = new Article();
   article.setSource(ArticleStoredFields.encode(command.source(), json));
   assertEquals(document, article.getSource());
   var restored = ArticleStoredFields.source(article, json);
   assertEquals(command.source(), restored);
   assertEquals(document, restored.fields().toString());
   assertEquals(json.readTree(document), json.valueToTree(new SourceResponse(restored.name(), restored.url())));
  }
 }
}
