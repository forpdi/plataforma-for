FROM node:24.24.0-slim@sha256:115c0283a4266dd3efe6c0cd3841738842d8fd66fb8b4fd2eebbaee2ff7d27b8 AS build

WORKDIR /usr/app
COPY package.json yarn.lock ./
RUN yarn install --frozen-lockfile --ignore-scripts
COPY . .
RUN yarn test && yarn build


FROM httpd:2.4.72@sha256:5642c166d304d04e619707ee189b69d0d0da10e5da1282139633b3ffef0093d8

# Correções de segurança que a imagem de base ainda não tem. O snapshot é o arquivo oficial do Debian, com todas as versões.
RUN mv /etc/apt/sources.list.d/debian.sources /tmp/ \
    && printf '%s\n' "Types: deb" "URIs: http://snapshot.debian.org/archive/debian-security/20261224T000000Z" \
        "Suites: trixie-security" "Components: main" "Check-Valid-Until: no" \
        "Signed-By: /usr/share/keyrings/debian-archive-keyring.pgp" > /etc/apt/sources.list.d/correcoes.sources \
    && apt-get update \
    && apt-get install -y --only-upgrade --no-install-recommends login.defs=1:4.17.5-0+deb13u1 passwd=1:4.17.5-0+deb13u1 \
    && rm -rf /etc/apt/sources.list.d/correcoes.sources /var/lib/apt/lists/* \
    && mv /tmp/debian.sources /etc/apt/sources.list.d/

COPY conf/httpd.conf conf/plataforma-for.conf /usr/local/apache2/conf/
RUN TRUSTED_PROXY=127.0.0.1 httpd -t && rm -rf /usr/local/apache2/htdocs/* /usr/local/apache2/cgi-bin
COPY --from=build /usr/app/dist/ /usr/local/apache2/htdocs/

# De onde chega o proxy HTTPS que fica à frente deste contêiner. O padrão são os endereços de redes internas.
ENV TRUSTED_PROXY="10.0.0.0/8 172.16.0.0/12 192.168.0.0/16 127.0.0.0/8 fc00::/7 ::1"

USER www-data
EXPOSE 8080
