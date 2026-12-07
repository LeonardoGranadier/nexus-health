package com.exemplo.agendamento.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

/** Autenticação de uma requisição com access token válido. O principal é o {@link UsuarioLogado}. */
public class UsuarioAutenticado extends AbstractAuthenticationToken {

    private final UsuarioLogado usuario;
    private final String token;

    public UsuarioAutenticado(UsuarioLogado usuario, String token) {
        super(List.of(new SimpleGrantedAuthority("ROLE_" + usuario.papel().name())));
        this.usuario = usuario;
        this.token = token;
        setAuthenticated(true);
    }

    @Override
    public UsuarioLogado getPrincipal() {
        return usuario;
    }

    @Override
    public String getCredentials() {
        return token;
    }

    @Override
    public String getName() {
        return String.valueOf(usuario.id());
    }
}
