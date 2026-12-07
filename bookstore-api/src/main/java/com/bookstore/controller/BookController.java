package com.bookstore.controller;

import com.bookstore.dto.BookDtos.BookRequest;
import com.bookstore.dto.BookDtos.BookResponse;
import com.bookstore.dto.BookDtos.BookSearchRequest;
import com.bookstore.dto.BookDtos.BookUpdateRequest;
import com.bookstore.dto.PageResponse;
import com.bookstore.service.BookService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** GET is public; writes are restricted to ADMIN in SecurityConfig. */
@Tag(name = "Books", description = "Browse and search books (public). Create, update and delete need ADMIN.")
@RestController
@RequestMapping("/api/books")
@RequiredArgsConstructor
public class BookController {

    private final BookService bookService;

    /**
     * List / filter / search with pagination, e.g.
     * {@code GET /api/books?keyword=tolkien&categoryIds=665f1c2a7b3e81d2c4f9a10b&minPrice=5&inStock=true&page=0&size=20&sort=price,asc}
     */
    @Operation(summary = "Search books", description = "Every filter is optional. Paging: page, size (max 100), sort, e.g. sort=price,desc.")
    @SecurityRequirements // public: no token needed
    @GetMapping
    public PageResponse<BookResponse> search(
            @ParameterObject BookSearchRequest filter,
            @PageableDefault(size = 20, sort = "title", direction = Sort.Direction.ASC) @ParameterObject Pageable pageable) {
        return bookService.search(filter, pageable);
    }

    @Operation(summary = "Get a book")
    @SecurityRequirements // public: no token needed
    @GetMapping("/{id}")
    public BookResponse get(@PathVariable ObjectId id) {
        return bookService.findById(id);
    }

    @Operation(summary = "Create a book (admin)")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookResponse create(@Valid @RequestBody BookRequest request) {
        return bookService.create(request);
    }

    @Operation(summary = "Update a book (admin)", description = "Only the fields sent change. An empty string clears description or coverImageUrl.")
    @PatchMapping("/{id}")
    public BookResponse update(@PathVariable ObjectId id, @Valid @RequestBody BookUpdateRequest request) {
        return bookService.update(id, request);
    }

    @Operation(summary = "Delete a book (admin)", description = "Also removes the book from every cart. Past orders keep their copy.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable ObjectId id) {
        bookService.delete(id);
    }
}
