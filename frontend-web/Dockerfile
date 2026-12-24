FROM node:24.24.0-slim@sha256:115c0283a4266dd3efe6c0cd3841738842d8fd66fb8b4fd2eebbaee2ff7d27b8 AS build

WORKDIR /usr/app
COPY package.json yarn.lock ./
RUN yarn install --frozen-lockfile --ignore-scripts
COPY . .
RUN yarn test && yarn build


FROM httpd:2.4.72@sha256:5642c166d304d04e619707ee189b69d0d0da10e5da1282139633b3ffef0093d8

COPY conf/httpd.conf conf/plataforma-for.conf /usr/local/apache2/conf/
RUN TRUSTED_PROXY=127.0.0.1 httpd -t && rm -rf /usr/local/apache2/htdocs/* /usr/local/apache2/cgi-bin
COPY --from=build /usr/app/dist/ /usr/local/apache2/htdocs/

# Endereço do proxy HTTPS que fica à frente deste contêiner. O padrão não confia em nenhum.
ENV TRUSTED_PROXY=127.0.0.1

USER www-data
EXPOSE 8080
