-- Changes to a posted story that wait for the Update button, kept beside what
-- readers get. The rules are in docs/models/waiting-changes.als.
--
-- waiting     the newest version as JSON, or NULL when readers have the latest
-- waiting_at  when it was last saved; the story's version while it is there
--
-- Kept out of doc on purpose: everything a visitor is sent is made from doc,
-- so nothing unposted can slip out with it.
ALTER TABLE stories ADD COLUMN waiting TEXT;
ALTER TABLE stories ADD COLUMN waiting_at TEXT;
