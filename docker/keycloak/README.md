# SEC-07 local Keycloak

From the repository root, start the development server and import the demo realm.

```sh
docker compose -f docker/keycloak/docker-compose.yml up -d
```

Wait for the [realm discovery document](http://localhost:8180/realms/java-deep-lab/.well-known/openid-configuration)
to respond. Set up the backend database using the [repository README](../../README.md), then start the
backend from its directory.

```sh
./mvnw spring-boot:run -Dspring-boot.run.arguments=--spring.profiles.active=education,keycloak
```

In PowerShell, use `.\mvnw.cmd` in place of `./mvnw`. The `keycloak` profile is for local development.
The startup guard rejects it with `public-demo` or `prod`.

Open the OAuth2 and OpenID Connect lab or call `GET /api/v1/labs/security/oidc/{experiment}` with
`discovery`, `client-credentials`, `role-mapping`, or `pkce`. The PKCE experiment runs offline.

The realm uses the fake development client secret `fake-dev-keycloak-lab-secret` and fake accounts
`alice` / `fake-dev-alice-password` and `bob` / `fake-dev-bob-password`. To change the client secret,
set `KEYCLOAK_LAB_CLIENT_SECRET` before importing a fresh realm and use the same value for the backend.
The confidential client enables direct access grants for the local role-mapping demo.

Stop the server with `docker compose -f docker/keycloak/docker-compose.yml down`.
