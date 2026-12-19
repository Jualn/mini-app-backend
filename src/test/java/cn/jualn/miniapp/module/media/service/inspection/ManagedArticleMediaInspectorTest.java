package cn.jualn.miniapp.module.media.service.inspection;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.third.cos.service.CosService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class ManagedArticleMediaInspectorTest {
 @Test void decodesJpegAndPngAndRejectsSpoofedMimeAndBrokenBytes() throws Exception {
  var inspector=new ManagedArticleMediaInspector(mock(CosService.class),new ObjectMapper());
  for(String format:new String[]{"png","jpeg"}) {
   Path path=Files.createTempFile("article-image-test-","."+format);
   try { ImageIO.write(new BufferedImage(2,3,BufferedImage.TYPE_INT_RGB),format,path.toFile());
    var metadata=inspector.image(path,Files.size(path),"image/"+format); assertEquals(2,metadata.width()); assertEquals(3,metadata.height());
    assertThrows(ContractProblemException.class,()->inspector.image(path,Files.size(path),"image/webp"));
   } finally { Files.deleteIfExists(path); }
  }
  Path broken=Files.createTempFile("article-broken-",".png");
  try { Files.writeString(broken,"This is not an image"); assertThrows(ContractProblemException.class,()->inspector.image(broken,Files.size(broken),"image/png")); }
  finally { Files.deleteIfExists(broken); }
 }
 @Test void webpIsActuallyDecodedThroughRegisteredImageIOProvider() throws Exception {
  var file=new org.springframework.core.io.ClassPathResource("article-media.webp").getFile().toPath();
  var metadata=new ManagedArticleMediaInspector(mock(CosService.class),new ObjectMapper()).image(file,Files.size(file),"image/webp");
  assertEquals("image/webp",metadata.contentType()); assertEquals(2,metadata.width()); assertEquals(2,metadata.height());
 }
 @Test void rejectsMismatchedRealSizeAndInvalidVideoHeader() throws Exception {
  var cos=mock(CosService.class); var inspector=new ManagedArticleMediaInspector(cos,new ObjectMapper());
  doAnswer(i->{Files.writeString(i.getArgument(1),"bytes"); return null;}).when(cos).downloadObject(anyString(),any(Path.class),anyLong());
  assertEquals(400,assertThrows(ContractProblemException.class,()->inspector.inspect("article/retained/9/a","IMAGE","image/png",999)).getStatus().value());
  assertEquals(400,assertThrows(ContractProblemException.class,()->inspector.inspect("article/retained/9/b","VIDEO","video/mp4",5)).getStatus().value());
 }
 @Test void disabledDeepInspectionAcceptsMp4HeaderWithoutInventingPlaybackMetadata() throws Exception {
  var cos=mock(CosService.class); var inspector=new ManagedArticleMediaInspector(cos,new ObjectMapper());
  byte[] header={0,0,0,24,'f','t','y','p','i','s','o','m'};
  doAnswer(i->{Files.write(i.getArgument(1),header); return null;}).when(cos).downloadObject(anyString(),any(Path.class),anyLong());
  var metadata=inspector.inspect("article/retained/9/b","VIDEO","video/mp4",header.length);
  assertEquals("video/mp4",metadata.contentType()); assertNull(metadata.width()); assertNull(metadata.height()); assertNull(metadata.durationSeconds());
  var attachment=cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata.builder().id(1L).kind("VIDEO")
    .contentType(metadata.contentType()).url("https://media.example/video").build();
  var json=new ObjectMapper().valueToTree(new cn.jualn.miniapp.module.media.api.attachment.AttachmentConverter().toVO(attachment));
  assertEquals(1,json.path("playback").size()); assertEquals("video/mp4",json.path("playback").path("contentType").asText());
  org.springframework.test.util.ReflectionTestUtils.setField(inspector,"ffprobePath",Path.of("target/nonexistent-ffprobe").toAbsolutePath().toString());
  assertEquals(503,assertThrows(ContractProblemException.class,()->inspector.inspect("article/retained/9/b","VIDEO","video/mp4",header.length)).getStatus().value());
 }

 @Test void documentRegistrationChecksFormatWithoutReadingContents() throws Exception {
     var cos = mock(CosService.class);
     var inspector = new ManagedArticleMediaInspector(cos, new ObjectMapper());
     String key = "article/retained/9/document";
     var pdf = "%PDF-1.7\nopaque body\n%%EOF\ntrailing data".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
     doAnswer(call -> { Files.write(call.getArgument(1), pdf); return null; })
             .when(cos).downloadObject(eq(key), any(Path.class), anyLong());
     assertEquals(pdf.length, inspector.inspect(key, "PDF", "application/pdf", pdf.length).sizeBytes());
     assertThrows(ContractProblemException.class, () -> inspector.inspect(key, "WORD", ArticleDocumentInspector.DOCX, pdf.length));
     assertThrows(ContractProblemException.class, () -> inspector.inspect(key, "WORD", "application/msword", pdf.length));
     assertThrows(ContractProblemException.class, () -> inspector.inspect(key, "PDF", "application/pdf", pdf.length + 1));
     assertThrows(ContractProblemException.class, () -> ArticleDocumentInspector.type("WORD", "material.docm"));
     assertThrows(ContractProblemException.class, () -> ArticleDocumentInspector.type("PDF", "material.pdf.exe"));

     byte[] truncated = "%PDF-1.7\nmissing end marker".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
     doAnswer(call -> { Files.write(call.getArgument(1), truncated); return null; })
             .when(cos).downloadObject(eq(key), any(Path.class), eq((long) truncated.length));
     assertThrows(ContractProblemException.class, () -> inspector.inspect(key, "PDF", "application/pdf", truncated.length));
 }

 @Test void acceptsWordContainersAndRejectsGenericZipAndOle(@org.junit.jupiter.api.io.TempDir Path directory) throws Exception {
     Path doc = directory.resolve("material.doc");
     try (var input = getClass().getResourceAsStream("/article-document/simple.doc")) {
         assertNotNull(input);
         Files.copy(input, doc);
     }
     ArticleDocumentInspector.verify(doc, "application/msword");

     Path docx = directory.resolve("material.docx");
     try (var document = new org.apache.poi.xwpf.usermodel.XWPFDocument(); var output = Files.newOutputStream(docx)) {
         document.createParagraph().createRun().setText("Public material");
         document.write(output);
     }
     ArticleDocumentInspector.verify(docx, ArticleDocumentInspector.DOCX);

     Path archive = directory.resolve("archive.zip");
     try (var zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(archive))) {
         zip.putNextEntry(new java.util.zip.ZipEntry("notes.txt"));
         zip.write(1);
     }
     assertThrows(ContractProblemException.class, () -> ArticleDocumentInspector.verify(archive, ArticleDocumentInspector.DOCX));

     Path spreadsheet = directory.resolve("sheet.xls");
     try (var workbook = new org.apache.poi.hssf.usermodel.HSSFWorkbook(); var output = Files.newOutputStream(spreadsheet)) {
         workbook.createSheet();
         workbook.write(output);
     }
     assertThrows(ContractProblemException.class, () -> ArticleDocumentInspector.verify(spreadsheet, "application/msword"));

     try (var file = new java.io.RandomAccessFile(docx.toFile(), "rw")) {
         file.setLength(file.length() - 22);
     }
     assertThrows(ContractProblemException.class, () -> ArticleDocumentInspector.verify(docx, ArticleDocumentInspector.DOCX));
 }

 @Test void documentLimitIsInclusiveAndOverLimitIsRejectedBeforeDownload() throws Exception {
     var cos = mock(CosService.class);
     var inspector = new ManagedArticleMediaInspector(cos, new ObjectMapper());
     String key = "article/retained/9/large";
     long max = ArticleDocumentInspector.MAX_BYTES;
     assertThrows(ContractProblemException.class, () -> inspector.inspect(key, "PDF", "application/pdf", max + 1));
     verifyNoInteractions(cos);
     doAnswer(call -> {
         try (var file = new java.io.RandomAccessFile(call.<Path>getArgument(1).toFile(), "rw")) {
             file.writeBytes("%PDF-1.7\n");
             file.seek(max - 7);
             file.writeBytes("\n%%EOF\n");
         }
         return null;
     }).when(cos).downloadObject(eq(key), any(Path.class), eq(max));
     assertEquals(max, inspector.inspect(key, "PDF", "application/pdf", max).sizeBytes());
 }

 @Test void documentCleanupFailureDoesNotReplaceTheIntegrityError() throws Exception {
     var cos = mock(CosService.class);
     var inspector = new ManagedArticleMediaInspector(cos, new ObjectMapper());
     var retained = new AtomicReference<Path>();
     doAnswer(call -> {
         Path file = call.getArgument(1);
         retained.set(file);
         Files.delete(file);
         Files.createDirectory(file);
         Files.writeString(file.resolve("locked"), "synthetic cleanup blocker");
         return null;
     }).when(cos).downloadObject(anyString(), any(Path.class), anyLong());

     try {
         var failure = assertThrows(ContractProblemException.class,
                 () -> inspector.inspect("article/retained/9/scan", "PDF", "application/pdf", ArticleDocumentInspector.MAX_BYTES));
         assertEquals(400, failure.getStatus().value());
         assertEquals("Uploaded size differs from declaration", failure.getErrors().get(0).detail());
     } finally {
         if (retained.get() != null) {
             Files.deleteIfExists(retained.get().resolve("locked"));
             Files.deleteIfExists(retained.get());
         }
     }
 }

}
