# Keycloak pre-compilado
FROM quay.io/keycloak/keycloak:26.2.4 AS build
ENV KC_DB=dev-file \
    KC_CACHE=local \
    KC_HEALTH_ENABLED=true \
    KC_FEATURES_DISABLED=impersonation,kerberos,device-flow,ciba,par
# "organization" stays enabled: Keycloak 26's default browser flow (Authorization Code login page) has an
# Organization step and fails with "Unable to find factory for AuthenticatorFactory: organization" without it.
# bcrypt hash provider (leroyguillaume/keycloak-bcrypt v1.7.0, sha256 b32a7557...c9f28): lets Keycloak verify the
# BCrypt hashes imported from Mongo, so existing accounts keep their password without a reset.
COPY providers/ /opt/keycloak/providers/
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.2.4
COPY --from=build /opt/keycloak/ /opt/keycloak/
# Realm baked in: Dokploy raw compose has no ./keycloak/realm on disk, so the bind mount comes up empty.
COPY realm/ /opt/keycloak/realm-seed/
