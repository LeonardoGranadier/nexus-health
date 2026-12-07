package com.exemplo.agendamento.repository;

import com.exemplo.agendamento.domain.Sessao;
import com.exemplo.agendamento.domain.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface SessaoRepository extends JpaRepository<Sessao, UUID> {

    /** Lock na sessão: duas renovações simultâneas com o mesmo refresh token não geram dois pares válidos. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sessao s join fetch s.usuario where s.refreshTokenHash = :hash")
    Optional<Sessao> findByRefreshTokenHashParaAtualizacao(@Param("hash") String hash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sessao s where s.id = :id")
    Optional<Sessao> findByIdParaAtualizacao(@Param("id") UUID id);

    /**
     * Consultado a cada requisição autenticada: o access token só vale enquanto a sessão estiver ativa e pertencer
     * ao usuário do token ({@code sub}). Devolve o usuário com papel e vínculos atuais, que prevalecem sobre as
     * claims.
     */
    @Query("""
            select u from Sessao s join s.usuario u
            where s.id = :id and u.id = :usuarioId and s.revogadaEm is null and s.expiraEm > :agora
              and u.ativo = true
            """)
    Optional<Usuario> usuarioDaSessaoAtiva(@Param("id") UUID id, @Param("usuarioId") Long usuarioId,
                                           @Param("agora") Instant agora);

    @Modifying
    @Query("update Sessao s set s.revogadaEm = :agora where s.usuario.id = :usuarioId and s.revogadaEm is null")
    int revogarTodasDoUsuario(@Param("usuarioId") Long usuarioId, @Param("agora") Instant agora);
}
