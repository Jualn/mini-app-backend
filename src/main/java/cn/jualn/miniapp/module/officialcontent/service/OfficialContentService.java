package cn.jualn.miniapp.module.officialcontent.service;

/** The public visibility fact needed by attachment reads; not a publication or management API. */
public interface OfficialContentService {
    boolean isPubliclyVisible(long id);
}
