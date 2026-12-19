package cn.jualn.miniapp.module.officialcontent;

import cn.jualn.miniapp.module.media.api.MediaQueries;
import cn.jualn.miniapp.module.media.api.MediaService;
import cn.jualn.miniapp.module.media.model.attachment.AttachmentMetadata;
import cn.jualn.miniapp.module.media.service.article.ArticleMediaService;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentLifecycle;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentRegistrationService;
import cn.jualn.miniapp.module.media.service.attachment.MediaQueriesService;
import cn.jualn.miniapp.module.media.service.inspection.ManagedAttachmentInspector;
import cn.jualn.miniapp.module.media.service.upload.MediaObjectKeys;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadRecordService;

import cn.jualn.miniapp.common.exception.ContractProblemException;
import cn.jualn.miniapp.common.enums.TargetType;
import cn.jualn.miniapp.common.exception.*;
import cn.jualn.miniapp.common.security.AdminStpUtil;
import cn.jualn.miniapp.module.authorization.model.RbacModels;
import cn.jualn.miniapp.module.authorization.service.access.CurrentAuthorization;
import cn.jualn.miniapp.module.authorization.service.access.RbacAuthorizationReader;
import cn.jualn.miniapp.module.admin.operation.service.AdminAuditJournal;
import cn.jualn.miniapp.common.web.StrongEtag;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentDetail;
import cn.jualn.miniapp.module.officialcontent.service.management.SaveOfficialContentCommand;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentCategory;
import cn.jualn.miniapp.module.officialcontent.model.OfficialContentStatus;
import cn.jualn.miniapp.module.officialcontent.web.*;
import cn.jualn.miniapp.module.officialcontent.web.management.*;
import cn.jualn.miniapp.module.officialcontent.service.management.OfficialContentManagement;
import cn.jualn.miniapp.module.officialcontent.service.management.OfficialPublication;
import cn.jualn.miniapp.module.officialcontent.service.management.OfficialPublicationWriter;
import cn.jualn.miniapp.module.officialcontent.api.OfficialContentSafetyChecks;
import cn.jualn.miniapp.module.officialcontent.service.query.OfficialContentQueries;
import cn.jualn.miniapp.module.officialcontent.mapper.*;
import cn.jualn.miniapp.module.media.service.upload.MediaUploadCredentials;
import cn.jualn.miniapp.module.media.mapper.*;
import cn.jualn.miniapp.module.media.service.attachment.AttachmentMapping;
import cn.jualn.miniapp.module.subject.service.SubjectExistenceService;
import cn.jualn.miniapp.third.cos.client.CosClient;
import cn.jualn.miniapp.third.cos.config.CosProperties;
import cn.jualn.miniapp.third.cos.service.CosService;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.mapper.MapperFactoryBean;
import org.mapstruct.factory.Mappers;
import org.springframework.context.annotation.*;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import javax.sql.DataSource;
import java.util.*;
import java.util.concurrent.*;
import java.time.LocalDateTime;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Real MySQL, Mapper, transaction proxy and MVC; administrator request identity and COS are test doubles. */
@EnabledIfSystemProperty(named="event.test.jdbcUrl", matches="jdbc:mysql://127[.]0[.]0[.]1:[0-9]+/official_content_test")
class OfficialContentDatabaseTest {
    AnnotationConfigApplicationContext context;
    OfficialContentManagement service;
    OfficialContentQueries queries;
    MediaUploadCredentials uploadCredentials;
    JdbcTemplate jdbc;
    MockMvc mvc;
    long image;
    long video;
    boolean allowed = true;
    AttachmentRegistrationService registration;
    final ObjectMapper json = new ObjectMapper().addMixIn(org.springframework.http.ProblemDetail.class,
            org.springframework.http.converter.json.ProblemDetailJacksonMixin.class);

    @BeforeEach void setup() {
        context = new AnnotationConfigApplicationContext(Config.class);
        service = context.getBean(OfficialContentManagement.class); queries = context.getBean(OfficialContentQueries.class); uploadCredentials = context.getBean(MediaUploadCredentials.class);
        jdbc = new JdbcTemplate(context.getBean(DataSource.class));
        jdbc.update("DELETE FROM event_attachment_link WHERE target_type=7");
        jdbc.update("DELETE FROM official_content");
        registration = context.getBean(AttachmentRegistrationService.class);
        var reader = context.getBean(RbacAuthorizationReader.class);
        var grant = new RbacModels.Grant("official", "fixture", "OFFICIAL_CONTENT", "GLOBAL",
                List.of("official-content:read", "official-content:edit", "official-content:publish",
                        "official-content:unpublish", "media:write"), null);
        when(reader.read(9L)).thenAnswer(call -> new RbacModels.Decision(9L, RbacModels.Source.ASSIGNMENT,
                "v", "c", LocalDateTime.now(java.time.ZoneOffset.UTC), true, allowed ? List.of(grant) : List.of()));
        identity();
        image = register("IMAGE", "党建图片", pendingUpload(".png")).getId();
        video = register("LINK", "宣传视频", pendingUpload(".mp4")).getId();
        var converter = new OfficialContentConverter();
        mvc = MockMvcBuilders.standaloneSetup(new OfficialContentController(queries, converter), new AdminOfficialContentController(service, queries, converter, context.getBean(OfficialPublication.class)))
                .setControllerAdvice(new GlobalExceptionHandler()).setMessageConverters(new MappingJackson2HttpMessageConverter(json)).build();
    }
    private String pendingUpload(String extension) {
        String key = MediaObjectKeys.uploadPrefix(TargetType.OFFICIAL_CONTENT, 9) + UUID.randomUUID() + extension;
        jdbc.update("INSERT INTO media_upload_record(user_id,target_type,object_key,status,cleanup_after) VALUES(9,7,?,0,DATE_ADD(NOW(),INTERVAL 1 HOUR))", key);
        return key;
    }

    private AttachmentMetadata register(String kind, String name, String key) {
        return registration.register(9L, UUID.randomUUID().toString(), kind, name, "https://cdn.example/" + key);
    }

    void identity() {
        var storage = mock(cn.dev33.satoken.context.model.SaStorage.class);
        Map<String,Object> values = new HashMap<>();
        when(storage.get(anyString())).thenAnswer(i -> values.get(i.getArgument(0)));
        when(storage.set(anyString(),any())).thenAnswer(i -> { values.put(i.getArgument(0),i.getArgument(1)); return storage; });
        when(storage.delete(anyString())).thenAnswer(i -> { values.remove(i.getArgument(0)); return storage; });
        cn.dev33.satoken.SaManager.getSaTokenContext().setContext(mock(cn.dev33.satoken.context.model.SaRequest.class),mock(cn.dev33.satoken.context.model.SaResponse.class),storage);
        AdminStpUtil.STP_LOGIC.switchTo(9L);
    }
    @AfterEach void cleanup() {
        cn.dev33.satoken.SaManager.getSaTokenContext().clearContext();
        if (context != null) context.close();
    }
    SaveOfficialContentCommand command(OfficialContentStatus status) {
        return new SaveOfficialContentCommand("党建资讯", "摘要", "正文\n第二段", "信息学科部党支部", OfficialContentCategory.NEWS, status, List.of(image), video);
    }
    String body(OfficialContentStatus status) throws Exception {
        return json.writeValueAsString(Map.of("title","党建资讯","summary","摘要","body","正文\n第二段","publisher","信息学科部党支部","category","NEWS","publishStatus",status.name(),"imageAttachmentIds",List.of(Long.toString(image)),"videoAttachmentId",Long.toString(video)));
    }
    String etag(OfficialContentDetail value) { return StrongEtag.of("official-content",value.id(),value.revision()); }

    @Test void createPublishReadRemoveVideoAndUnpublishThroughMvc() throws Exception {
        var create = mvc.perform(post("/v1/admin/official-contents").contentType("application/json").content(body(OfficialContentStatus.DRAFT)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.publishStatus").value("DRAFT"))
                .andExpect(header().exists("ETag")).andExpect(header().exists("Location")).andReturn();
        long id = json.readTree(create.getResponse().getContentAsString()).get("id").asLong();
        mvc.perform(get("/v1/official-contents/"+id)).andExpect(status().isNotFound());
        mvc.perform(get("/v1/admin/official-contents").param("publishStatus", "DRAFT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(Long.toString(id)))
                .andExpect(jsonPath("$.items[0].publishStatus").value("DRAFT"))
                .andExpect(jsonPath("$.items[0].publishedAt").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.items[0].body").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.items[0].images").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.items[0].video").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.items[0].revision").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.nextCursor").doesNotHaveJsonPath());
        mvc.perform(get("/v1/official-contents"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        var published = mvc.perform(put("/v1/admin/official-contents/"+id).header("If-Match",create.getResponse().getHeader("ETag")).contentType("application/json").content(body(OfficialContentStatus.PUBLISHED)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.video.kind").value("VIDEO")).andReturn();
        mvc.perform(get("/v1/official-contents/"+id)).andExpect(status().isOk()).andExpect(jsonPath("$.images[0].attachmentId").value(Long.toString(image))).andExpect(jsonPath("$.body").value("正文\n第二段"));
        var entity = queries.getManaged(id); var first = entity.publishedAt();
        var noVideo = new SaveOfficialContentCommand("已编辑","摘要","新正文","信息学科部党支部",OfficialContentCategory.E_SAFETY,OfficialContentStatus.PUBLISHED,List.of(image),null);
        entity = service.replace(id,noVideo,etag(entity));
        assertNull(jdbc.queryForObject("SELECT video_attachment_id FROM official_content WHERE id=?",Long.class,id));
        assertNull(queries.getPublished(id).video()); assertEquals(first,entity.publishedAt());
        entity = service.replace(id,command(OfficialContentStatus.UNPUBLISHED),etag(entity));
        mvc.perform(get("/v1/official-contents/"+id)).andExpect(status().isNotFound());
        assertThrows(ContractProblemException.class,() -> service.replace(id,command(OfficialContentStatus.DRAFT),etag(queries.getManaged(id))));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM media_attachment WHERE id=?",Integer.class,image));
        var republished = service.replace(id,command(OfficialContentStatus.PUBLISHED),etag(entity));
        assertEquals(first,republished.publishedAt());
    }
    @Test void revisionsAndMissingVersionNeverOverwrite() throws Exception {
        var entity = service.create(command(OfficialContentStatus.DRAFT));
        var newer = service.replace(entity.id(),command(OfficialContentStatus.PUBLISHED),etag(entity));
        mvc.perform(put("/v1/admin/official-contents/"+entity.id()).header("If-Match",etag(entity)).contentType("application/json").content(body(OfficialContentStatus.UNPUBLISHED)))
                .andExpect(status().isPreconditionFailed()).andExpect(jsonPath("$.type").value("/problems/revision-mismatch"));
        mvc.perform(put("/v1/admin/official-contents/"+entity.id()).contentType("application/json").content(body(OfficialContentStatus.UNPUBLISHED))).andExpect(status().isPreconditionRequired());
        assertEquals(newer.revision(),queries.getManaged(entity.id()).revision());
        assertEquals("PUBLISHED",queries.getManaged(entity.id()).publishStatus());
    }
    @Test void unregisteredReferenceRollsBackSubjectAndLinks() {
        var entity = service.create(command(OfficialContentStatus.DRAFT));
        jdbc.update("INSERT INTO media_attachment(type,kind,registered,url,original_name) VALUES(1,'IMAGE',0,'https://outside.example/legacy.jpg','legacy')");
        Long legacy = jdbc.queryForObject("SELECT MAX(id) FROM media_attachment",Long.class);
        var invalid = new SaveOfficialContentCommand("不应保存","","不应保存","党支部",OfficialContentCategory.NEWS,OfficialContentStatus.PUBLISHED,List.of(legacy),null);
        assertThrows(ContractProblemException.class,() -> service.replace(entity.id(),invalid,etag(entity)));
        var saved = queries.getManaged(entity.id());
        assertEquals("DRAFT",saved.publishStatus()); assertEquals(entity.revision(),saved.revision()); assertEquals("党建资讯",saved.title());
        assertEquals(image,saved.images().get(0).getId()); assertNotNull(saved.video());
    }
    @Test void permissionsAreServiceOwnedAndCallerCannotPublishOnCreate() throws Exception {
        mvc.perform(post("/v1/admin/official-contents").contentType("application/json").content(body(OfficialContentStatus.PUBLISHED))).andExpect(status().isBadRequest());
        allowed=false;
        mvc.perform(post("/v1/admin/official-contents").contentType("application/json").content(body(OfficialContentStatus.DRAFT))).andExpect(status().isForbidden());
        var denied = assertThrows(ContractProblemException.class, () -> queries.listManaged(null, null, null, 20));
        assertEquals(403, denied.getStatus().value());
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM official_content",Integer.class));
    }
    @Test void categoriesAreFilteredBeforePagingAndCursorsBindFilters() {
        for (int i=0;i<3;i++) { var v=service.create(command(OfficialContentStatus.DRAFT)); service.replace(v.id(),command(OfficialContentStatus.PUBLISHED),etag(v)); }
        var page = queries.listPublished(OfficialContentCategory.NEWS,null,1);
        assertEquals(1,page.items().size()); assertTrue(page.hasMore());
        assertEquals(1,queries.listPublished(OfficialContentCategory.NEWS,page.nextCursor(),1).items().size());
        assertTrue(queries.listPublished(OfficialContentCategory.INFO_RED,null,1).items().isEmpty());
        assertThrows(ContractProblemException.class,() -> queries.listPublished(OfficialContentCategory.INFO_RED,page.nextCursor(),1));
        assertThrows(ContractProblemException.class,() -> queries.listManaged(OfficialContentCategory.NEWS,null,page.nextCursor(),1));
    }
    @Test void managedOfficialUploadBindsOnRegistrationAndRejectsOtherOperator() {
        assertThrows(ContractProblemException.class, () -> uploadCredentials.generateUploadCredential(TargetType.OFFICIAL_CONTENT, List.of("video.mp4")));
        String key = pendingUpload(".mp4");
        assertThrows(ContractProblemException.class, () -> registration.register(10L, UUID.randomUUID().toString(),
                "LINK", "视频", "https://cdn.example/" + key));
        assertNull(jdbc.queryForObject("SELECT bound_attachment_id FROM media_upload_record WHERE object_key=?", Long.class, key));
        var attachment = register("LINK", "视频", key);
        assertEquals("CANDIDATE", attachment.getRetention());
        assertEquals(attachment.getId(), jdbc.queryForObject("SELECT bound_attachment_id FROM media_upload_record WHERE object_key=?", Long.class, key));
        assertNull(jdbc.queryForObject("SELECT bound_target_id FROM media_upload_record WHERE object_key=?", Long.class, key));
        String snapshot = jdbc.queryForObject("SELECT object_key FROM media_attachment WHERE id=?", String.class, attachment.getId());
        assertNotNull(snapshot);
        assertTrue(snapshot.startsWith(MediaObjectKeys.retainedPrefix(TargetType.OFFICIAL_CONTENT, 9)));
        // Since V74 registration only reserves a candidate. The first business link retains the immutable copy.
        assertEquals(0, jdbc.queryForObject("SELECT status FROM media_upload_record WHERE object_key=?", Integer.class, snapshot));
        var draft = service.create(new SaveOfficialContentCommand("党建资讯", "摘要", "正文", "党支部",
                OfficialContentCategory.NEWS, OfficialContentStatus.DRAFT, List.of(), attachment.getId()));
        assertEquals(attachment.getId(), draft.video().getId());
        assertEquals("FORMAL", draft.video().getRetention());
        assertEquals(1, jdbc.queryForObject("SELECT status FROM media_upload_record WHERE object_key=?", Integer.class, snapshot));
        assertEquals(attachment.getId(), jdbc.queryForObject("SELECT bound_attachment_id FROM media_upload_record WHERE object_key=?", Long.class, snapshot));
        assertNull(jdbc.queryForObject("SELECT bound_target_id FROM media_upload_record WHERE object_key=?", Long.class, snapshot));
    }
    @Test void twoEditorsWithSameVersionHaveOneWinner() throws Exception {
        var entity=service.create(command(OfficialContentStatus.DRAFT));
        var pool=Executors.newFixedThreadPool(2); var start=new CountDownLatch(1);
        Callable<Integer> attempt=() -> {
            identity(); start.await();
            try { service.replace(entity.id(),command(OfficialContentStatus.PUBLISHED),etag(entity)); return 200; }
            catch (ContractProblemException ex) { return ex.getStatus().value(); }
            finally { cn.dev33.satoken.SaManager.getSaTokenContext().clearContext(); }
        };
        try { var a=pool.submit(attempt); var b=pool.submit(attempt); start.countDown(); assertEquals(Set.of(200,412),Set.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS))); }
        finally { pool.shutdownNow(); }
        assertEquals(2,queries.getManaged(entity.id()).revision());
    }
    @Test void newReferenceTypeDoesNotChangeOldData() {
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM post WHERE title='旧帖子'",Integer.class));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM event_attachment_link WHERE target_type=2 AND target_id=123",Integer.class));
    }

    @Configuration(proxyBeanMethods=false) @EnableTransactionManagement(proxyTargetClass=true)
    static class Config {
        @Bean cn.jualn.miniapp.common.mapper.EnumConverter enums() { return new cn.jualn.miniapp.common.mapper.EnumConverter(); }
        @Bean AttachmentMapping converter() { return Mappers.getMapper(AttachmentMapping.class); }
        @Bean DataSource dataSource() { return new DriverManagerDataSource(System.getProperty("event.test.jdbcUrl")+"?sslMode=DISABLED&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai","root",""); }
        @Bean DataSourceTransactionManager transactions(DataSource data) { return new DataSourceTransactionManager(data); }
        @Bean SqlSessionFactory sqlSessions(DataSource data) throws Exception {
            var factory=new MybatisSqlSessionFactoryBean(); factory.setDataSource(data);
            var configuration=new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true); factory.setConfiguration(configuration);
            var global = new com.baomidou.mybatisplus.core.config.GlobalConfig();
            global.setMetaObjectHandler(new cn.jualn.miniapp.config.MybatisPlusConfig().metaObjectHandler(java.time.Clock.systemUTC()));
            factory.setGlobalConfig(global);
            factory.setMapperLocations(new ClassPathResource("mapper/OfficialContentMapper.xml"),new ClassPathResource("mapper/MediaAttachmentMapper.xml"),new ClassPathResource("mapper/MediaUploadRecordMapper.xml"));
            return factory.getObject();
        }
        @Bean MapperFactoryBean<OfficialContentMapper> contents(SqlSessionFactory sessions) { var bean=new MapperFactoryBean<>(OfficialContentMapper.class);bean.setSqlSessionFactory(sessions);return bean; }
        @Bean MapperFactoryBean<MediaAttachmentMapper> attachments(SqlSessionFactory sessions) { var bean=new MapperFactoryBean<>(MediaAttachmentMapper.class);bean.setSqlSessionFactory(sessions);return bean; }
        @Bean MapperFactoryBean<MediaUploadRecordMapper> records(SqlSessionFactory sessions) { var bean=new MapperFactoryBean<>(MediaUploadRecordMapper.class);bean.setSqlSessionFactory(sessions);return bean; }
        @Bean MapperFactoryBean<AttachmentRegistrationMapper> intents(SqlSessionFactory sessions) {
            var bean = new MapperFactoryBean<>(AttachmentRegistrationMapper.class);
            bean.setSqlSessionFactory(sessions);
            return bean;
        }
        @Bean CosClient cos() {
            var cos = mock(CosClient.class);
            when(cos.buildPublicUrl(anyString())).thenAnswer(i -> "https://cdn.example/" + i.getArgument(0));
            Map<String, String> copies = new ConcurrentHashMap<>();
            doAnswer(i -> { copies.put(i.getArgument(1), i.getArgument(0)); return null; })
                    .when(cos).copyObject(anyString(), anyString());
            doAnswer(i -> {
                var source = Objects.requireNonNull(copies.get(i.getArgument(0)));
                java.nio.file.Path file = i.getArgument(1);
                if (source.endsWith(".png")) {
                    var image = new java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_RGB);
                    assertTrue(javax.imageio.ImageIO.write(image, "png", file.toFile()));
                } else {
                    java.nio.file.Files.writeString(file, "synthetic LINK content");
                }
                return null;
            }).when(cos).downloadObject(anyString(), any(java.nio.file.Path.class), anyLong());
            return cos;
        }
        @Bean CosService cosService(CosClient cos) {
            return new CosService(cos, new CosProperties("unused", "unused", "campus-123", "ap-test",
                    "https://cdn.example", 600, "cdn.example"), new ObjectMapper());
        }
        @Bean RbacAuthorizationReader reader() { return mock(RbacAuthorizationReader.class); }
        @Bean CurrentAuthorization authorization(RbacAuthorizationReader reader) { return new CurrentAuthorization(reader); }
        @Bean ManagedAttachmentInspector inspector(CosService cos) { return new ManagedAttachmentInspector(cos, new ObjectMapper()); }
        @Bean ArticleMediaService articleMedia() { return mock(ArticleMediaService.class); }
        @Bean MediaUploadRecordService uploads(MediaUploadRecordMapper records, CosService cos, ManagedAttachmentInspector inspector) {
            return new MediaUploadRecordService(records, cos, inspector);
        }
        @Bean AttachmentRegistrationService registration(AttachmentRegistrationMapper intents, MediaAttachmentMapper attachments,
                MediaUploadRecordMapper records, MediaUploadRecordService uploads, ArticleMediaService article,
                ManagedAttachmentInspector inspector, CurrentAuthorization auth, CosService cos, AttachmentMapping converter,
                DataSourceTransactionManager tx) {
            return new AttachmentRegistrationService(intents, attachments, records, uploads, article, inspector, auth, cos,
                    converter, new ObjectMapper(), tx);
        }
        @Bean MediaService media(MediaAttachmentMapper attachments, CosService cos, MediaUploadRecordService uploads,
                AttachmentMapping converter) {
            return new AttachmentLifecycle(converter, attachments, mock(SubjectExistenceService.class), cos, null, null, uploads);
        }
        @Bean MediaUploadCredentials uploadCredentials(CurrentAuthorization auth, CosService cos, MediaUploadRecordService uploads) {
            return new MediaUploadCredentials(auth, cos, uploads);
        }
        @Bean OfficialContentQueries officialQueries(OfficialContentMapper mapper, MediaQueries queries, CurrentAuthorization auth) {
            return new OfficialContentQueries(auth, mapper, queries);
        }
        @Bean OfficialContentManagement officialContent(OfficialContentMapper mapper, MediaService media,
                MediaQueries queries, CurrentAuthorization auth) {
            return new OfficialContentManagement(mock(AdminAuditJournal.class), auth, mapper, media, queries);
        }
        @Bean OfficialPublication publication(OfficialContentMapper mapper, MediaQueries queries, CurrentAuthorization auth) {
            return new OfficialPublication(auth, mapper, queries, mock(OfficialPublicationWriter.class),
                    mock(OfficialContentSafetyChecks.class));
        }
        @Bean MediaQueries mediaQueries(AttachmentMapping c, MediaAttachmentMapper a, ArticleMediaService article) {
            return new MediaQueriesService(c, a, mock(SubjectExistenceService.class), article);
        }
    }
}
