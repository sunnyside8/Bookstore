package com.bookstore.controller;

import com.bookstore.dto.CategoryDtos.CategoryRequest;
import com.bookstore.dto.CategoryDtos.CategoryResponse;
import com.bookstore.dto.CategoryDtos.CategoryUpdateRequest;
import com.bookstore.service.CategoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.bson.types.ObjectId;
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

import java.util.List;

/** GET is public; writes are restricted to ADMIN in SecurityConfig. */
@Tag(name = "Categories", description = "List categories (public). Create, update and delete need ADMIN.")
@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @Operation(summary = "List categories", description = "Sorted by name.")
    @SecurityRequirements // public: no token needed
    @GetMapping
    public List<CategoryResponse> list() {
        return categoryService.findAll();
    }

    @Operation(summary = "Get a category")
    @SecurityRequirements // public: no token needed
    @GetMapping("/{id}")
    public CategoryResponse get(@PathVariable ObjectId id) {
        return categoryService.findById(id);
    }

    @Operation(summary = "Create a category (admin)", description = "Names are unique, ignoring case.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@Valid @RequestBody CategoryRequest request) {
        return categoryService.create(request);
    }

    @Operation(summary = "Update a category (admin)", description = "Only the fields sent change. Renaming to a name that exists (ignoring case) is a 409.")
    @PatchMapping("/{id}")
    public CategoryResponse update(@PathVariable ObjectId id, @Valid @RequestBody CategoryUpdateRequest request) {
        return categoryService.update(id, request);
    }

    @Operation(summary = "Delete a category (admin)", description = "Fails with 409 while the category still has books.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable ObjectId id) {
        categoryService.delete(id);
    }
}
