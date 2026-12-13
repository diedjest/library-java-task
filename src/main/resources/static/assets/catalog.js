import { libraryApi } from "./library-api.js";
import { coverStyle, renderGenres, renderStatus } from "./book-view.js";
import { createBookDialogs } from "./book-dialogs.js";

const byId = id => document.getElementById(id);
const navButtons = [...document.querySelectorAll("[data-filter]")];
const searchForm = byId("search-form");
const searchQuery = byId("search-query");
const searchMode = byId("search-mode");
const clearSearchButton = byId("clear-search");
const rowTemplate = byId("book-row");
const listHeading = byId("list-heading");
const bookList = byId("book-list");
const resultCount = byId("result-count");
const catalogHeading = byId("catalog-heading");
const catalogContent = byId("catalog-content");
const catalogState = byId("catalog-state");
const announcement = byId("catalog-announcement");
const stateTitle = byId("catalog-state-title");
const stateIcon = byId("catalog-state-icon");
const stateMessage = byId("catalog-state-message");
const stateAction = byId("catalog-state-action");
const notification = byId("notification");
const formatNumber = new Intl.NumberFormat("ru");
const sectionTitles = { all: "Все книги", AVAILABLE: "Книги в наличии", BORROWED: "Выданные книги" };

let inventory = null;
let results = [];
let search = null;
let statusFilter = "all";
let catalogRequest;
let catalogError = null;
let notificationTimer;

const dialogs = createBookDialogs((message) => {
    inventory = null;
    if (message) {
        notify(message);
    }
    void loadCatalog();
});

function renderStats() {
    const borrowed = inventory?.filter(book => book.status === "BORROWED").length;
    byId("total-count").textContent = inventory ? formatNumber.format(inventory.length) : "—";
    byId("borrowed-count").textContent = inventory ? formatNumber.format(borrowed) : "—";
    byId("available-count").textContent = inventory ? formatNumber.format(inventory.length - borrowed) : "—";
}

function renderRow(book) {
    const row = rowTemplate.content.firstElementChild.cloneNode(true);
    row.dataset.bookId = book.id;
    row.querySelector(".book-spine").dataset.cover = coverStyle(book);
    row.querySelector(".book-title").textContent = book.title;
    row.querySelector(".book-author").textContent = book.author;
    row.querySelector(".book-isbn").textContent = book.isbn;
    renderGenres(row.querySelector(".genre-list"), book.genres);
    renderStatus(row.querySelector(".book-status"), book.status);
    return row;
}

function showCatalogState({ title, message = "", action, label, icon = "·" }) {
    stateTitle.textContent = title;
    stateMessage.textContent = message;
    stateMessage.hidden = !message;
    stateAction.hidden = !action;
    stateAction.textContent = label ?? "";
    stateAction.onclick = action ?? null;
    stateIcon.classList.toggle("spinner", Boolean(catalogRequest));
    stateIcon.textContent = catalogRequest ? "" : icon;
}

function renderCatalog() {
    const filtered = statusFilter === "all" ? results : results.filter(book => book.status === statusFilter);
    const loading = Boolean(catalogRequest);
    const showBooks = !loading && !catalogError && filtered.length > 0;
    catalogHeading.textContent = sectionTitles[statusFilter];
    catalogContent.setAttribute("aria-busy", String(loading));
    bookList.hidden = !showBooks;
    listHeading.hidden = !showBooks;
    catalogState.hidden = showBooks;
    resultCount.hidden = loading || Boolean(catalogError);
    resultCount.textContent = formatNumber.format(filtered.length);
    const rows = document.createDocumentFragment();
    if (showBooks) {
        for (const book of filtered) {
            rows.append(renderRow(book));
        }
    }
    bookList.replaceChildren(rows);

    if (loading) {
        announcement.textContent = "Загружаем книги";
        showCatalogState({ title: "Загружаем книги…" });
    } else if (catalogError) {
        const invalidQuery = catalogError.status === 400 && Boolean(search);
        announcement.textContent = catalogError.message;
        showCatalogState({
            title: invalidQuery ? "Проверьте поисковый запрос" : "Не удалось загрузить каталог",
            message: catalogError.message,
            action: invalidQuery ? () => searchQuery.focus() : () => void loadCatalog(),
            label: invalidQuery ? "Исправить запрос" : "Повторить",
            icon: "!"
        });
    } else {
        announcement.textContent = `Количество книг в списке: ${filtered.length}`;
        if (!showBooks) {
            showEmptyState();
        }
    }
}

function showEmptyState() {
    if (search) {
        showCatalogState({
            title: "Книги не найдены",
            message: "Проверьте запрос или очистите поиск, чтобы снова увидеть каталог.",
            action: resetSearch,
            label: "Очистить поиск",
            icon: "?"
        });
    } else if (inventory.length === 0) {
        showCatalogState({
            title: "Полка пока пуста",
            action: dialogs.openEditor,
            label: "Добавить книгу",
            icon: "+"
        });
    } else {
        showCatalogState({
            title: statusFilter === "BORROWED" ? "Сейчас нет выданных книг" : "Сейчас нет доступных книг",
            action: () => selectStatus("all"),
            label: "Показать все книги",
            icon: "—"
        });
    }
}

async function loadCatalog() {
    catalogRequest?.abort();
    const controller = new AbortController();
    catalogRequest = controller;
    catalogError = null;
    renderCatalog();
    try {
        const fullCatalogue = inventory ?? libraryApi.list(null, controller.signal);
        const searchResults = search ? libraryApi.list(search, controller.signal) : fullCatalogue;
        const [allBooks, visibleBooks] = await Promise.all([fullCatalogue, searchResults]);
        if (!controller.signal.aborted) {
            inventory = allBooks;
            results = visibleBooks;
        }
    } catch (error) {
        if (!controller.signal.aborted) {
            catalogError = error;
        }
    } finally {
        if (catalogRequest === controller) {
            catalogRequest = null;
            renderStats();
            renderCatalog();
        }
    }
}

function selectStatus(status) {
    statusFilter = status;
    for (const button of navButtons) {
        button.setAttribute("aria-pressed", String(button.dataset.filter === status));
    }
    renderCatalog();
}

function updateClearButton() {
    clearSearchButton.hidden = !searchQuery.value && !search;
}

function resetSearch() {
    searchForm.reset();
    searchModeChanged();
    search = null;
    updateClearButton();
    searchQuery.focus();
    void loadCatalog();
}

function searchModeChanged() {
    searchQuery.placeholder = searchMode.value === "isbn" ? "ISBN-10 или ISBN-13" : "Имя или фамилия автора";
}

function notify(message) {
    clearTimeout(notificationTimer);
    notification.hidden = false;
    notification.textContent = message;
    notificationTimer = setTimeout(() => {
        notification.hidden = true;
    }, 4500);
}

searchForm.addEventListener("submit", event => {
    event.preventDefault();
    const query = searchQuery.value.trim();
    search = query ? { mode: searchMode.value, query } : null;
    updateClearButton();
    void loadCatalog();
});
searchQuery.addEventListener("input", updateClearButton);
searchQuery.addEventListener("search", () => {
    if (!searchQuery.value && search) {
        resetSearch();
    }
});
searchMode.addEventListener("change", searchModeChanged);
clearSearchButton.addEventListener("click", resetSearch);

for (const button of navButtons) {
    button.addEventListener("click", () => selectStatus(button.dataset.filter));
}
bookList.addEventListener("click", event => {
    const row = event.target.closest("[data-book-id]");
    if (row) {
        dialogs.openBook(row.dataset.bookId);
    }
});
byId("add-book").addEventListener("click", dialogs.openEditor);
void loadCatalog();
