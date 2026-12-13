const booksUrl = new URL("../api/books", import.meta.url);

class ApiError extends Error {
    constructor(response, problem) {
        super(problem?.detail || (response.status >= 500
            ? "Сервер временно недоступен. Повторите попытку"
            : "Не удалось выполнить запрос"));
        this.code = problem?.code;
        this.status = response.status;
        this.fieldErrors = Array.isArray(problem?.errors) ? problem.errors : [];
    }
}

async function request(url, { method = "GET", data, signal } = {}) {
    const headers = { Accept: "application/json, application/problem+json" };
    const options = { method, headers, signal };
    if (data !== undefined) {
        headers["Content-Type"] = "application/json";
        options.body = JSON.stringify(data);
    }

    let response;
    try {
        response = await fetch(url, options);
    } catch (error) {
        if (error.name === "AbortError") {
            throw error;
        }
        throw new Error("Не удалось связаться с сервером. Проверьте подключение и повторите попытку", { cause: error });
    }

    if (!response.ok) {
        const problem = await response.json().catch(() => null);
        throw new ApiError(response, problem);
    }
    if (response.status === 204) {
        return null;
    }
    try {
        return await response.json();
    } catch (error) {
        if (error.name === "AbortError") {
            throw error;
        }
        throw new Error("Сервер вернул ответ в неожиданном формате", { cause: error });
    }
}

function bookUrl(id, action) {
    const path = `${booksUrl.href}/${encodeURIComponent(id)}`;
    return action ? `${path}/${action}` : path;
}

export const libraryApi = {
    list(search, signal) {
        const url = new URL(booksUrl);
        if (search) {
            url.searchParams.set(search.mode, search.query);
        }
        return request(url, { signal });
    },
    get(id, signal) {
        return request(bookUrl(id), { signal });
    },
    create(data) {
        return request(booksUrl, { method: "POST", data });
    },
    update(id, data) {
        return request(bookUrl(id), { method: "PUT", data });
    },
    addGenre(id, genre) {
        return request(bookUrl(id, "genres"), { method: "POST", data: { genre } });
    },
    borrow(id, borrowerName) {
        return request(bookUrl(id, "borrow"), { method: "POST", data: { borrowerName } });
    },
    returnBook(id, version) {
        return request(bookUrl(id, "return"), { method: "POST", data: { version } });
    },
    remove(id) {
        return request(bookUrl(id), { method: "DELETE" });
    }
};
