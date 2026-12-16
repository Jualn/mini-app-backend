package cn.jualn.miniapp.module.officialcontent.api;

/** The public visibility fact needed by attachment reads; not a publication or management API. */
public interface OfficialContentVisibility {
    boolean isPubliclyVisible(long id);
}
