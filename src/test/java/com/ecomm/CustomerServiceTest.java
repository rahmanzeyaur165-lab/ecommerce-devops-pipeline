package com.ecomm;

import com.ecomm.model.Customer;
import com.ecomm.repository.CustomerRepository;
import com.ecomm.service.CustomerService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

    @Mock
    private CustomerRepository customerRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private CustomerService customerService;

    @Test
    void registrationCannotSetAnIdOrElevateItsRole() {
        Customer request = new Customer();
        request.setId(1L);
        request.setUsername("new-customer");
        request.setPassword("plain-text");
        request.setRole("ADMIN");
        when(passwordEncoder.encode("plain-text")).thenReturn("encoded-password");
        when(customerRepository.save(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        Customer registered = customerService.registerCustomer(request);

        assertNull(registered.getId());
        assertEquals("USER", registered.getRole());
        assertEquals("encoded-password", registered.getPassword());
        verify(customerRepository).save(request);
    }
}
