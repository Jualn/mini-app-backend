-- Post/category relationships use primary IDs; these retired dictionary codes are not reference keys.
ALTER TABLE post_category DROP INDEX uk_post_category_code, DROP COLUMN code;
ALTER TABLE topic DROP INDEX uk_topic_code, DROP COLUMN code;
