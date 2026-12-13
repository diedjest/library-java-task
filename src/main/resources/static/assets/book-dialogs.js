import { libraryApi } from "./library-api.js";
import { coverStyle, renderGenres, renderStatus } from "./book-view.js";

const byId = id => document.getElementById(id);
const MAX_GENRES = 3;
const ISBN_PATTERN = /^(?:[0-9]{9}[0-9X]|[0-9]{13})$/;
const actions = {
    genre: {
        title: "Добавить жанр",
        label: "Жанр",
        field: "genre",
        required: "Введите название жанра.",
        button: "Добавить",
        success: "Жанр добавлен",
        run: ({ id }, genre) => libraryApi.addGenre(id, genre)
    },
    borrow: {
        title: "Выдать книгу",
        label: "Имя читателя",
        field: "borrowerName",
        required: "Введите имя читателя.",
        button: "Выдать",
        success: "Книга выдана",
        run: ({ id }, borrowerName) => libraryApi.borrow(id, borrowerName)
    },
    return: {
        title: "Принять книгу обратно",
        button: "Принять обратно",
        success: "Книга возвращена",
        run: ({ id, version }) => libraryApi.returnBook(id, version)
    },
    delete: {
        title: "Удалить книгу?",
        button: "Удалить книгу",
        success: "Книга удалена",
        danger: true,
        run: ({ id }) => libraryApi.remove(id)
    }
};

function showMessage(element, message = "") {
    element.textContent = message;
    element.hidden = !message;
}

function setBusy(form, busy) {
    form.closest("dialog").setAttribute("aria-busy", String(busy));
    for (const control of form.querySelectorAll("button, input")) {
        control.disabled = busy;
    }
}

function allowDismiss(dialog) {
    dialog.addEventListener("click", event => {
        if (event.target.closest("[data-close]") && dialog.getAttribute("aria-busy") !== "true") {
            dialog.close();
        }
    });
    dialog.addEventListener("cancel", event => {
        if (dialog.getAttribute("aria-busy") === "true") {
            event.preventDefault();
        }
    });
}

function setFieldError(controls, element, message) {
    showMessage(element, message);
    for (const control of controls) {
        if (message) {
            control.setAttribute("aria-invalid", "true");
        } else {
            control.removeAttribute("aria-invalid");
        }
    }
}

export function createBookDialogs(onChange) {
    const bookDialog = byId("book-dialog");
    const details = byId("book-details");
    const detailState = byId("book-dialog-state");
    const retryBook = byId("retry-book");
    const loanButton = byId("change-loan");
    const deleteButton = byId("delete-book");
    const addGenreButton = byId("add-genre");
    const editorDialog = byId("editor-dialog");
    const editorForm = byId("editor-form");
    const editorError = byId("editor-error");
    const saveBook = byId("save-book");
    const reloadEditor = byId("reload-editor");
    const genreInputs = [...editorForm.querySelectorAll('input[name="genres"]')];
    const actionDialog = byId("action-dialog");
    const actionForm = byId("action-form");
    const actionField = byId("action-field");
    const actionValue = byId("action-value");
    const actionError = byId("action-error");
    const actionFieldError = byId("action-field-error");
    const submitAction = byId("submit-action");
    const reloadActionBook = byId("reload-action-book");
    const editorFields = {
        title: [byId("editor-book-title")],
        author: [byId("editor-author")],
        isbn: [byId("editor-isbn")],
        genres: genreInputs
    };

    let activeBook;
    let activeBookId;
    let bookRequest;
    let editorBook;
    let staleEditor = false;
    let currentAction;

    function renderBook(book, feedback) {
        activeBook = book;
        const borrowed = book.status === "BORROWED";
        const genreLimitReached = book.genres.length >= MAX_GENRES;
        byId("detail-spine").dataset.cover = coverStyle(book);
        byId("detail-title").textContent = book.title;
        byId("detail-author").textContent = book.author;
        byId("detail-isbn").textContent = book.isbn;
        byId("detail-borrower").textContent = book.borrowerName ?? "";
        byId("detail-borrower-row").hidden = !borrowed;
        renderGenres(byId("detail-genres"), book.genres);
        renderStatus(byId("detail-status"), book.status);
        loanButton.textContent = borrowed ? "Принять обратно" : "Выдать книгу";
        deleteButton.hidden = borrowed;
        addGenreButton.hidden = genreLimitReached;
        byId("detail-genre-limit").hidden = !genreLimitReached;
        showMessage(detailState);
        retryBook.hidden = true;
        details.hidden = false;
        showMessage(byId("book-feedback"), feedback);
    }

    async function loadBook(id) {
        bookRequest?.abort();
        const controller = new AbortController();
        bookRequest = controller;
        activeBookId = id;
        activeBook = null;
        details.hidden = true;
        retryBook.hidden = true;
        showMessage(detailState, "Загружаем карточку…");
        try {
            const book = await libraryApi.get(id, controller.signal);
            if (!controller.signal.aborted) {
                renderBook(book);
            }
        } catch (error) {
            if (!controller.signal.aborted) {
                showMessage(detailState, error.message);
                retryBook.hidden = error.status === 404;
            }
        } finally {
            if (bookRequest === controller) {
                bookRequest = null;
            }
        }
    }

    function openBook(id) {
        void loadBook(id);
        if (!bookDialog.open) {
            bookDialog.showModal();
        }
    }

    function editorFieldError(field, message) {
        setFieldError(editorFields[field], byId(`${field}-error`), message);
    }

    function clearEditorErrors() {
        showMessage(editorError);
        for (const field of Object.keys(editorFields)) {
            editorFieldError(field, "");
        }
    }

    function fillEditor(book) {
        editorBook = book;
        editorFields.title[0].value = book?.title ?? "";
        editorFields.author[0].value = book?.author ?? "";
        editorFields.isbn[0].value = book?.isbn ?? "";
        for (const [index, input] of genreInputs.entries()) {
            input.value = book?.genres[index] ?? "";
        }
    }

    function openEditor(book) {
        staleEditor = false;
        reloadEditor.hidden = true;
        clearEditorErrors();
        fillEditor(book);
        byId("editor-title").textContent = book ? "Редактировать книгу" : "Добавить книгу";
        saveBook.disabled = false;
        editorDialog.showModal();
    }

    function editorData() {
        const fields = new FormData(editorForm);
        return {
            title: fields.get("title").trim(),
            author: fields.get("author").trim(),
            isbn: fields.get("isbn").trim(),
            genres: fields.getAll("genres").map(genre => genre.trim()).filter(Boolean)
        };
    }

    function validateEditor(data) {
        const errors = {};
        if (!data.title) {
            errors.title = "Введите название книги.";
        }
        if (!data.author) {
            errors.author = "Введите имя автора.";
        }
        if (!ISBN_PATTERN.test(data.isbn.replace(/[\s-]/g, "").toUpperCase())) {
            errors.isbn = "Введите ISBN-10 или ISBN-13.";
        }
        if (!data.genres.length) {
            errors.genres = "Укажите хотя бы один жанр.";
        } else if (new Set(data.genres.map(genre => genre.toLowerCase())).size !== data.genres.length) {
            errors.genres = "Укажите разные жанры.";
        }
        for (const [field, message] of Object.entries(errors)) {
            editorFieldError(field, message);
        }
        const firstField = Object.keys(errors)[0];
        if (firstField) {
            editorFields[firstField][0].focus();
        }
        return !firstField;
    }

    function reportEditorFailure(error) {
        if (error.code === "CONCURRENT_UPDATE") {
            staleEditor = true;
            reloadEditor.hidden = false;
        }
        if (error.code === "DUPLICATE_ISBN") {
            editorFieldError("isbn", error.message);
            return;
        }
        for (const violation of error.fieldErrors ?? []) {
            const field = violation.field.split("[")[0];
            if (Object.hasOwn(editorFields, field)) {
                editorFieldError(field, violation.message);
            }
        }
        showMessage(editorError, error.message);
    }

    async function saveEditor(event) {
        event.preventDefault();
        if (staleEditor || saveBook.disabled) {
            return;
        }
        clearEditorErrors();
        const data = editorData();
        if (!validateEditor(data)) {
            return;
        }

        const previousBook = editorBook;
        setBusy(editorForm, true);
        try {
            const saved = previousBook
                ? await libraryApi.update(previousBook.id, { ...data, version: previousBook.version })
                : await libraryApi.create(data);
            editorDialog.close();
            if (previousBook) {
                renderBook(saved, "Изменения сохранены");
            } else {
                activeBookId = saved.id;
                bookDialog.showModal();
                renderBook(saved, "Книга добавлена");
            }
            onChange();
        } catch (error) {
            reportEditorFailure(error);
        } finally {
            setBusy(editorForm, false);
            saveBook.disabled = staleEditor;
            editorForm.querySelector('[aria-invalid="true"]')?.focus();
        }
    }

    async function reloadEditorBook() {
        setBusy(editorForm, true);
        try {
            const latest = await libraryApi.get(editorBook.id);
            staleEditor = false;
            reloadEditor.hidden = true;
            clearEditorErrors();
            fillEditor(latest);
            renderBook(latest);
            onChange();
        } catch (error) {
            showMessage(editorError, error.message);
        } finally {
            setBusy(editorForm, false);
            saveBook.disabled = staleEditor;
            (staleEditor ? reloadEditor : editorFields.title[0]).focus();
        }
    }

    function openAction(action) {
        currentAction = actions[action];
        byId("action-title").textContent = currentAction.title;
        byId("action-description").textContent = `«${activeBook.title}»`;
        byId("action-label").textContent = currentAction.label ?? "";
        actionField.hidden = !currentAction.field;
        actionValue.required = Boolean(currentAction.field);
        actionValue.value = "";
        submitAction.textContent = currentAction.button;
        submitAction.classList.toggle("button--danger", Boolean(currentAction.danger));
        submitAction.classList.toggle("button--primary", !currentAction.danger);
        reloadActionBook.hidden = true;
        showMessage(actionError);
        setFieldError([actionValue], actionFieldError, "");
        actionDialog.showModal();
        if (currentAction.field) {
            actionValue.focus();
        } else {
            actionForm.querySelector("footer [data-close]").focus();
        }
    }

    async function runAction(event) {
        event.preventDefault();
        if (submitAction.disabled) {
            return;
        }
        const action = currentAction;
        const value = actionValue.value.trim();
        reloadActionBook.hidden = true;
        showMessage(actionError);
        setFieldError([actionValue], actionFieldError, "");
        if (action.field && !value) {
            setFieldError([actionValue], actionFieldError, action.required);
            actionValue.focus();
            return;
        }

        setBusy(actionForm, true);
        try {
            const book = await action.run(activeBook, value);
            actionDialog.close();
            if (book) {
                renderBook(book, action.success);
                onChange();
            } else {
                bookDialog.close();
                byId("catalog-heading").focus();
                onChange(action.success);
            }
        } catch (error) {
            const fieldError = error.fieldErrors?.find(violation => violation.field === action.field);
            if (fieldError) {
                setFieldError([actionValue], actionFieldError, fieldError.message);
            } else {
                showMessage(actionError, error.message);
            }
            reloadActionBook.hidden = error.status !== 409 && error.status !== 404;
        } finally {
            setBusy(actionForm, false);
        }
    }

    for (const dialog of [bookDialog, editorDialog, actionDialog]) {
        allowDismiss(dialog);
    }
    bookDialog.addEventListener("close", () => {
        if (!bookDialog.open) {
            bookRequest?.abort();
        }
    });
    retryBook.addEventListener("click", () => void loadBook(activeBookId));
    byId("edit-book").addEventListener("click", () => openEditor(activeBook));
    addGenreButton.addEventListener("click", () => openAction("genre"));
    loanButton.addEventListener("click", () => openAction(activeBook.status === "BORROWED" ? "return" : "borrow"));
    deleteButton.addEventListener("click", () => openAction("delete"));
    editorForm.addEventListener("submit", saveEditor);
    reloadEditor.addEventListener("click", reloadEditorBook);
    actionForm.addEventListener("submit", runAction);
    reloadActionBook.addEventListener("click", () => {
        actionDialog.close();
        void loadBook(activeBookId);
        onChange();
    });
    for (const [field, controls] of Object.entries(editorFields)) {
        for (const control of controls) {
            control.addEventListener("input", () => editorFieldError(field, ""));
        }
    }
    actionValue.addEventListener("input", () => setFieldError([actionValue], actionFieldError, ""));

    return { openBook, openEditor: () => openEditor(null) };
}
