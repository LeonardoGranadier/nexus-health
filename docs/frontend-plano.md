# Frontend Nexus Health — NH-12A

Baseline backend: NH-11, 690 testes aprovados, migrations V1–V14.

Contratos confirmados:
- POST /api/auth/login {email,senha} → tipo, accessToken, refreshToken, expiraEmSegundos.
- POST /api/auth/renovacao {refreshToken} → novo par; rotação e uso único.
- GET /api/auth/eu → id, email, papel, pacienteId, medicoId, ativo.
- POST /api/auth/logout → 204.

Fase A: login, sessão em memória, renovação coordenada, logout, tema, navegação por perfil e
estrutura responsiva. Sem dados simulados. Vite proxy de mesma origem durante desenvolvimento.
Fase B: /api/dashboard/operacional, /especialidades, /ocupacao, /financeiro conforme perfil.
Fases C–H: agenda, pacientes, médicos, fila, prontuário, financeiro, portal, testes E2E.
Não há alteração no backend Java ou migrations. Sem commit/push.

Stack desta fase: React, TypeScript estrito, React Router, Vite, CSS responsivo e Lucide. Tailwind,
shadcn/ui, TanStack Query, Recharts e testes E2E ficam para as fases de integração, evitando
dependências ainda não utilizadas.

Validação: npm install gerou package-lock.json; cinco testes Node passaram e build TypeScript/Vite aprovado.
Teste E2E com API real e a suíte Maven permanecem pendentes neste ambiente.
