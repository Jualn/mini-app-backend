CREATE TABLE growth_mobile_pdf (
    post_id BIGINT NOT NULL,
    file_position TINYINT UNSIGNED NOT NULL,
    name VARCHAR(255) NOT NULL,
    object_key VARCHAR(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    size_bytes BIGINT NOT NULL,
    PRIMARY KEY (post_id, file_position),
    UNIQUE KEY uk_growth_mobile_pdf_object (object_key),
    CONSTRAINT fk_growth_mobile_pdf_record FOREIGN KEY (post_id) REFERENCES post_growth_record (post_id),
    CONSTRAINT ck_growth_mobile_pdf_position CHECK (file_position BETWEEN 1 AND 9),
    CONSTRAINT ck_growth_mobile_pdf_size CHECK (size_bytes BETWEEN 1 AND 209715200)
) ENGINE=InnoDB COMMENT='Temporary mobile Web PDF references, independent of growth publishing';
