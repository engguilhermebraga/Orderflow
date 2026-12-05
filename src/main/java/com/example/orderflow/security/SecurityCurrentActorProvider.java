package com.example.orderflow.security;

import com.example.orderflow.domain.order.OrderActor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class SecurityCurrentActorProvider implements CurrentActorProvider {
    @Override
    public OrderActor currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken
                || !(authentication.getPrincipal() instanceof OrderflowPrincipal principal)) {
            throw new UnauthenticatedOrderRequestException();
        }
        return new OrderActor(principal.companyId(), principal.userId(), principal.role());
    }
}
