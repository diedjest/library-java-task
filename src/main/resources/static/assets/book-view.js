export function coverStyle(book) {
    const lastCharacter = book.isbn.at(-1);
    return lastCharacter.charCodeAt(0) % 5;
}

export function renderGenres(list, genres) {
    const tags = genres.map(genre => {
        const tag = document.createElement("li");
        tag.className = "genre-tag";
        tag.textContent = genre;
        return tag;
    });
    list.replaceChildren(...tags);
}

export function renderStatus(element, status) {
    const borrowed = status === "BORROWED";
    element.classList.toggle("book-status--borrowed", borrowed);
    element.textContent = borrowed ? "Выдана" : "В наличии";
}
