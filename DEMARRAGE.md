# Nafas Pilates by Azza

## Démarrage local sous Windows

Prépare une base PostgreSQL nommée `nafas` sur le port 5432 et un JDK 17 ou supérieur. Angular 21 accepte Node.js 22 à partir de 22.12, ou Node.js 24.

Dans PowerShell, depuis la racine de cette archive, ouvre deux terminaux.

### Backend

```powershell
cd backend\backend
$db = Get-Credential -UserName postgres -Message 'Connexion PostgreSQL locale'
$env:NAFAS_DB_PASSWORD = $db.GetNetworkCredential().Password
$env:NAFAS_COOKIE_SECURE = 'false'
.\mvnw.cmd spring-boot:run
```

Si nécessaire, règle aussi `NAFAS_DB_URL` et `NAFAS_DB_USER`. Le démarrage crée `public.users` si elle est absente, puis valide son schéma. Si une table issue de l’ancien script existe avec `role_id` au lieu de `role`, sauvegarde la base et migre-la avant de réutiliser les comptes. Pour tester une première installation dans ce cas, tu peux utiliser une nouvelle base vide et modifier `NAFAS_DB_URL`. Les comptes dont le mot de passe avait été enregistré en clair nécessitent une réinitialisation ou un reprovisionnement.

`schema.sql` crée aussi les tables `studio_courses`, `studio_sessions` et `session_bookings` si elles n’existent pas. Les séances et inscriptions annulées sont conservées ; les heures sont stockées comme instants et saisies/affichées en `Africa/Tunis`.

### Frontend

```powershell
cd frontend
npm.cmd ci
npm.cmd start -- --port 4300
```

Ouvre http://localhost:4300/. Les pages sont `/inscription`, `/connexion`, `/mon-compte`, `/admin/planning` et `/admin/cours` (`/admin` redirige vers le planning). Les liens d’administration sont réservés au rôle ADMIN ; cours, planning et inscriptions sont gérés depuis ces pages. Le proxy de développement transmet `/api` à Spring Boot sur le port 8080. Utilise le même hôte dans le navigateur pendant tout le test.

### Créer le compte d’Azza

Au premier démarrage, ajoute ces variables dans le terminal du backend avant de lancer Maven. Choisis un mot de passe unique d’au moins 12 caractères et de 72 octets UTF-8 au maximum.

```powershell
$env:NAFA_ADMIN_EMAIL = 'adresse-admin-a-remplacer@example.com'
$env:NAFA_ADMIN_USERNAME = 'azza'
$admin = Get-Credential -UserName azza -Message 'Mot de passe du nouveau compte admin'
$env:NAFA_ADMIN_PASSWORD = $admin.GetNetworkCredential().Password
```

L’adresse doit être distincte de celle des comptes clients. Le provisionnement ne modifie pas un compte admin existant et refuse de promouvoir automatiquement un compte client. Une fois le compte créé, les trois variables admin peuvent être retirées du terminal.

## Authentification et déploiement

Le jeton d’authentification est un identifiant de session opaque, stocké dans le cookie HttpOnly `JSESSIONID`. Angular lit le profil et le rôle via `GET /api/user/me`. Le cookie lisible `XSRF-TOKEN` sert à la protection CSRF et est distinct du cookie de session. Le serveur exige le rôle ADMIN sur `/api/admin/**`.

En production, utilise HTTPS et laisse `NAFAS_COOKIE_SECURE` à `true`. Sers `/api` sous la même origine que le frontend via un proxy du déploiement. Les sessions sont gérées par l’instance Spring Boot.

Pour vérifier en local, inscris un compte, confirme la présence de son email et de son rôle USER dans pgAdmin sous `public.users`, connecte-toi, recharge la page, puis déconnecte-toi. Le compte cliente doit recevoir 403 sur `GET /api/admin/access`, le compte Azza doit recevoir 204.

Commandes de vérification : `npm.cmd run build` et `npm.cmd test -- --watch=false` dans frontend, `.\mvnw.cmd test` dans backend\backend. Le test Java utilise une base H2 isolée.
