# Nexus Health Frontend — NH-12A

Java 21/Spring Boot continua no diretório pai. Frontend React + TypeScript + Vite,
React Router e Lucide. Identidade visual azul/teal, baseada no briefing aprovado.

## Executar

1. Inicie o backend conforme README principal e configure o administrador inicial em .env, sem usar valores de exemplo em produção.
2. Node 22.12+ ou 24; entre em frontend/, execute npm ci e npm run dev.
3. Abra http://127.0.0.1:5173. O proxy Vite encaminha /api ao backend em localhost:8080.
4. Se necessário, copie .env.example para .env.local e altere NEXUS_API_TARGET.

Não é necessário alterar CORS do backend. Em produção, configure um reverse proxy HTTPS no mesmo domínio
que encaminhe /api ao backend e sirva dist/ com fallback de rotas SPA.

## Segurança e escopo

Tokens somente em memória; recarregar a página exige novo login. Sem localStorage/sessionStorage para tokens.
Renovação única coordenada (refresh rotativo), repetição limitada a uma resposta 401; logout tenta revogar sessão
na API e limpa memória mesmo em falha de rede. Não existe recuperação de senha no contrato atual.
O tema é a única preferência persistida localmente. O backend é a autoridade das permissões.

Login, perfil real (/api/auth/eu), layout, menus e configurações de tema implementados.
Módulos marcados Em breve ainda não são páginas funcionais; nenhum indicador fictício.

## Verificação

npm test (testes da sessão e permissões; Node 22.12+ com suporte a strip-types)
npm run typecheck
npm run build

Backend: mvn clean verify no diretório pai.

Resultado neste ambiente: npm install, npm test (5/5) e npm run build (TypeScript + Vite) passaram.
Não foi executado E2E contra backend real; validar login localmente, com o banco e a API ativos.
