package com.exemplo.agendamento.support;

import com.exemplo.agendamento.security.UsuarioAutenticado;
import com.exemplo.agendamento.security.UsuarioLogado;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.support.WithSecurityContextFactory;

import java.util.UUID;

public class ComUsuarioSecurityContextFactory implements WithSecurityContextFactory<ComUsuario> {

    @Override
    public SecurityContext createSecurityContext(ComUsuario anotacao) {
        UsuarioLogado usuario = new UsuarioLogado(anotacao.id(), anotacao.papel(),
                anotacao.pacienteId() == 0 ? null : anotacao.pacienteId(),
                anotacao.medicoId() == 0 ? null : anotacao.medicoId(),
                UUID.randomUUID());
        SecurityContext contexto = SecurityContextHolder.createEmptyContext();
        contexto.setAuthentication(new UsuarioAutenticado(usuario, "token-ficticio"));
        return contexto;
    }
}
