package com.bookstore.service;

import com.bookstore.constants.ErrorMessages;
import com.bookstore.dto.CategoryDtos.CategoryRequest;
import com.bookstore.dto.CategoryDtos.CategoryResponse;
import com.bookstore.dto.CategoryDtos.CategoryUpdateRequest;
import com.bookstore.exception.ConflictException;
import com.bookstore.exception.ResourceNotFoundException;
import com.bookstore.model.Category;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.bookstore.util.PartialUpdate.setIfPresent;

@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final BookRepository bookRepository;

    public List<CategoryResponse> findAll() {
        return categoryRepository.findAll(Sort.by("name")).stream().map(CategoryResponse::from).toList();
    }

    public CategoryResponse findById(ObjectId id) {
        return CategoryResponse.from(load(id));
    }

    public CategoryResponse create(CategoryRequest request) {
        ensureNameAvailable(request.name(), null);
        Category category = new Category();
        apply(category, request);
        return CategoryResponse.from(categoryRepository.save(category));
    }

    /** Partial update: only the fields present in the request change. */
    public CategoryResponse update(ObjectId id, CategoryUpdateRequest request) {
        // A new name must not clash with another category (409); the repository writes only the fields sent.
        setIfPresent(request.name(), name -> ensureNameAvailable(name, id));
        return CategoryResponse.from(categoryRepository.updateCategory(id, request)
                .orElseThrow(() -> ResourceNotFoundException.of("Category", id)));
    }

    public void delete(ObjectId id) {
        Category category = load(id);
        if (bookRepository.existsByCategoryId(id)) {
            throw new ConflictException(String.format(ErrorMessages.CATEGORY_HAS_BOOKS, category.getName()));
        }
        categoryRepository.delete(category);
    }

    // --- used by BookService ---

    Category load(ObjectId id) {
        return categoryRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Category", id));
    }

    Map<ObjectId, CategoryResponse> findByIds(Collection<ObjectId> ids) {
        return categoryRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Category::getId, CategoryResponse::from, (a, b) -> a));
    }

    private Optional<Category> findByName(String name) {
        return categoryRepository.findByNormalizedName(name.trim().toLowerCase());
    }

    private void ensureNameAvailable(String name, ObjectId currentId) {
        findByName(name)
                .filter(existing -> !existing.getId().equals(currentId))
                .ifPresent(existing -> {
                    throw new ConflictException(String.format(ErrorMessages.CATEGORY_ALREADY_EXISTS, name.trim()));
                });
    }

    private static void apply(Category category, CategoryRequest request) {
        category.setName(request.name().trim())
                .setDescription(request.description());
    }
}
