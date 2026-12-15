package cn.jualn.miniapp.module.notify.web.catalog;
import cn.jualn.miniapp.module.notify.service.capability.NotificationCatalog;
@org.mapstruct.Mapper(componentModel="spring")
public interface NotificationCatalogConverter {
    NotificationCatalogResponse.Options options(NotificationCatalog.Options value);
    NotificationCatalogResponse.Status status(NotificationCatalog.Status value);
    NotificationCatalogResponse.Summary summary(NotificationCatalog.Summary value);
}
