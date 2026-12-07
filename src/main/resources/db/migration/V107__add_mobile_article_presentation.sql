CREATE TABLE mobile_article_presentation (
    article_id BIGINT UNSIGNED NOT NULL PRIMARY KEY,
    view_offset INT UNSIGNED NOT NULL,
    like_offset INT UNSIGNED NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE mobile_article_comment_presentation (
    article_id BIGINT UNSIGNED NOT NULL,
    comment_id BIGINT UNSIGNED NOT NULL,
    display_created_at DATETIME NOT NULL,
    PRIMARY KEY (article_id, comment_id),
    CONSTRAINT fk_mobile_article_comment_presentation
        FOREIGN KEY (article_id) REFERENCES mobile_article_presentation(article_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
