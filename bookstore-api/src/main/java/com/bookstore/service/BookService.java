package com.bookstore.service;

import com.bookstore.constants.ErrorMessages;
import com.bookstore.dto.BookDtos.BookRequest;
import com.bookstore.dto.BookDtos.BookResponse;
import com.bookstore.dto.BookDtos.BookSearchRequest;
import com.bookstore.dto.BookDtos.BookUpdateRequest;
import com.bookstore.dto.BookSearchCriteria;
import com.bookstore.dto.CategoryDtos.CategoryResponse;
import com.bookstore.dto.PageResponse;
import com.bookstore.exception.BadRequestException;
import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.Book;
import com.bookstore.model.Category;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CartRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.bookstore.util.PartialUpdate.setIfPresent;

@Service
@RequiredArgsConstructor
public class BookService {

    private final BookRepository bookRepository;
    private final CartRepository cartRepository;
    private final CategoryService categoryService;

    public PageResponse<BookResponse> search(BookSearchRequest filter, Pageable pageable) {
        if (filter.minPrice() != null && filter.maxPrice() != null && filter.minPrice().compareTo(filter.maxPrice()) > 0) {
            throw new BadRequestException(ErrorMessages.MIN_PRICE_ABOVE_MAX_PRICE);
        }
        BookSearchCriteria criteria = new BookSearchCriteria(filter.keyword(), filter.title(), filter.author(),
                filter.categoryIds(), filter.minPrice(), filter.maxPrice(), filter.inStock());

        Page<Book> page = bookRepository.search(criteria, pageable);
        Map<ObjectId, CategoryResponse> categories = categoryService.findByIds(
                page.getContent().stream().map(Book::getCategoryId).distinct().toList());
        return PageResponse.of(page, book -> BookResponse.from(book, categories.get(book.getCategoryId())));
    }

    public BookResponse findById(ObjectId id) {
        return toResponse(load(id));
    }

    public BookResponse create(BookRequest request) {
        ensureEditionAvailable(request.title(), request.author(), request.releaseDate(), null);
        Book book = new Book();
        Category category = apply(book, request);
        return BookResponse.from(bookRepository.save(book), CategoryResponse.from(category));
    }

    /** Partial update: only the fields present in the request change. */
    public BookResponse update(ObjectId id, BookUpdateRequest request) {
        // A new category must exist (404 otherwise); the repository writes only the fields that were sent.
        setIfPresent(request.categoryId(), categoryService::load);
        // A new title, author or release date must not make this book match another one (409). Each may be
        // sent alone, so the others come from the stored book.
        if (request.title() != null || request.author() != null || request.releaseDate() != null) {
            Book current = load(id);
            ensureEditionAvailable(Optional.ofNullable(request.title()).orElse(current.getTitle()),
                    Optional.ofNullable(request.author()).orElse(current.getAuthor()),
                    Optional.ofNullable(request.releaseDate()).orElse(current.getReleaseDate()), id);
        }
        return toResponse(bookRepository.updateBook(id, request)
                .orElseThrow(() -> ResourceNotFoundException.of("Book", id)));
    }

    public void delete(ObjectId id) {
        Book book = load(id);
        bookRepository.delete(book);
        cartRepository.removeBookFromAllCarts(id);
        // Past orders keep their own snapshot of title/price, so they are unaffected.
    }

    Book load(ObjectId id) {
        return bookRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Book", id));
    }

    private BookResponse toResponse(Book book) {
        CategoryResponse category = categoryService.findByIds(List.of(book.getCategoryId())).get(book.getCategoryId());
        return BookResponse.from(book, category);
    }

    /** Create only: a new book gets every field from the request. Updates go through {@link #update}. */
    private Category apply(Book book, BookRequest request) {
        Category category = categoryService.load(request.categoryId());
        book.setTitle(request.title().trim())
                .setAuthor(request.author().trim())
                .setDescription(request.description())
                .setReleaseDate(request.releaseDate())
                .setPrice(request.price())
                .setStock(request.stock())
                .setCategoryId(category.getId())
                .setCoverImageUrl(StringUtils.hasText(request.coverImageUrl()) ? request.coverImageUrl() : null);
        return category;
    }

    /**
     * Throws a 409 if another book has the same title, author and release date; title and author are compared
     * ignoring case and surrounding spaces. Books without a release date count as one edition of their own. The unique index on {@code normalizedTitle} + {@code normalizedAuthor}
     * + {@code releaseDate} also stops two requests that pass this check at the same time.
     */
    private void ensureEditionAvailable(String title, String author, LocalDate releaseDate, ObjectId currentId) {
        bookRepository.findEdition(Book.normalize(title), Book.normalize(author), releaseDate)
                .filter(existing -> !existing.getId().equals(currentId))
                .ifPresent(existing -> {
                    throw new ConflictException(existing.getReleaseDate() == null
                            ? String.format(ErrorMessages.BOOK_WITHOUT_RELEASE_DATE_ALREADY_EXISTS,
                                    existing.getTitle(), existing.getAuthor())
                            : String.format(ErrorMessages.BOOK_ALREADY_EXISTS,
                                    existing.getTitle(), existing.getAuthor(), existing.getReleaseDate()));
                });
    }

}
