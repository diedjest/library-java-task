ALTER TABLE books
    ADD CONSTRAINT ck_book_title CHECK (title ~ '[^[:space:]]'),
    ADD CONSTRAINT ck_book_author CHECK (author ~ '[^[:space:]]'),
    ADD CONSTRAINT ck_book_isbn CHECK (isbn ~ '[^[:space:]]'),
    ADD CONSTRAINT ck_book_borrower_nonblank CHECK (borrower_name IS NULL OR borrower_name ~ '[^[:space:]]'),
    ADD CONSTRAINT ck_book_version CHECK (version >= 0);

ALTER TABLE book_genres
    ADD CONSTRAINT ck_genre_name CHECK (genre ~ '[^[:space:]]'),
    ADD CONSTRAINT ck_genre_position CHECK (position BETWEEN 0 AND 2);
CREATE UNIQUE INDEX uq_book_genres_name
    ON book_genres (book_id, lower(btrim(genre, E' \t\r\n\f\013')));

-- Lock parent rows before changing genres so checks cannot race across transactions.
CREATE FUNCTION lock_genre_parent() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' THEN
        PERFORM id FROM books WHERE id = NEW.book_id FOR UPDATE;
    ELSIF TG_OP = 'DELETE' THEN
        PERFORM id FROM books WHERE id = OLD.book_id FOR UPDATE;
    ELSE
        PERFORM id FROM books WHERE id IN (OLD.book_id, NEW.book_id) ORDER BY id FOR UPDATE;
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER lock_genre_parent BEFORE INSERT OR UPDATE OR DELETE ON book_genres
    FOR EACH ROW EXECUTE FUNCTION lock_genre_parent();

-- A save temporarily removes all genres, so check the minimum at COMMIT, not per statement.
CREATE FUNCTION check_book_has_genres() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    ids uuid[];
    book uuid;
BEGIN
    IF TG_TABLE_NAME = 'books' THEN
        ids := ARRAY[NEW.id];
    ELSIF TG_OP = 'INSERT' THEN
        ids := ARRAY[NEW.book_id];
    ELSIF TG_OP = 'DELETE' THEN
        ids := ARRAY[OLD.book_id];
    ELSE
        ids := ARRAY[OLD.book_id, NEW.book_id];
    END IF;
    FOREACH book IN ARRAY ids LOOP
        IF EXISTS (SELECT 1 FROM books WHERE id = book)
                AND NOT EXISTS (SELECT 1 FROM book_genres WHERE book_id = book) THEN
            RAISE EXCEPTION 'A book needs at least one genre'
                USING ERRCODE = '23514', CONSTRAINT = 'ck_book_has_genres';
        END IF;
    END LOOP;
    RETURN NULL;
END;
$$;
CREATE CONSTRAINT TRIGGER check_book_genres_on_books AFTER INSERT OR UPDATE ON books
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_book_has_genres();
CREATE CONSTRAINT TRIGGER check_book_genres_on_genres AFTER INSERT OR UPDATE OR DELETE ON book_genres
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION check_book_has_genres();

-- Fail migration explicitly if an existing catalogue already contains genre-less books.
DO $$ BEGIN
    IF EXISTS (SELECT 1 FROM books b WHERE NOT EXISTS (SELECT 1 FROM book_genres g WHERE g.book_id=b.id)) THEN
        RAISE EXCEPTION 'Existing books without genres must be repaired before migration';
    END IF;
END $$;
