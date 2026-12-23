package com.ecomm;

import com.ecomm.model.Category;
import com.ecomm.repository.CategoryRepository;
import com.ecomm.service.CategoryService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private CategoryService categoryService;

    @Test
    void saveCategoryDelegatesToRepository() {
        Category category = new Category();
        category.setName("Electronics");
        when(categoryRepository.save(category)).thenReturn(category);

        assertSame(category, categoryService.saveCategory(category));
        verify(categoryRepository).save(category);
    }
}
