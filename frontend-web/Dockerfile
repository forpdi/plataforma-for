FROM node:24.24.0-slim@sha256:57701ab7c5e907b8a28c043c4ae5dad66156fc2016bc05602f07d688cf2c0202 AS build

WORKDIR /usr/app
COPY package.json yarn.lock ./
RUN yarn install --frozen-lockfile --ignore-scripts
COPY . .
RUN yarn test && yarn build


FROM httpd:2.4.72@sha256:1d8c9f08f254f0c26dd44956602919754ee47cc82290f6ab57ea8b89ee9490fc

COPY conf/httpd.conf conf/plataforma-for.conf /usr/local/apache2/conf/
RUN TRUSTED_PROXY=127.0.0.1 httpd -t && rm -rf /usr/local/apache2/htdocs/* /usr/local/apache2/cgi-bin
COPY --from=build /usr/app/dist/ /usr/local/apache2/htdocs/

# Endereço do proxy HTTPS que fica à frente deste contêiner. O padrão não confia em nenhum.
ENV TRUSTED_PROXY=127.0.0.1

USER www-data
EXPOSE 8080
