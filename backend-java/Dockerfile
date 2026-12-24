FROM maven:3.9.16-eclipse-temurin-17@sha256:1a352420f7aba21f5ad08df31bab55f74c013fb491f1ae8ab1dd7ff9ed698584 AS build

WORKDIR /usr/app
COPY . .
COPY conf/docker.dev.properties prd.properties
# --strict-checksums recusa arquivos que não conferem com o publicado no Maven Central.
RUN mvn -B -ntp --strict-checksums -f libs/pom.xml clean install \
    && mvn -B -ntp --strict-checksums clean package -P prd


FROM quay.io/wildfly/wildfly:42.0.1.Final-jdk25@sha256:45c931977da6caa8737508b2dbd83df2c6011a08b0e3b9ae43b1e9b7e70d9ae7

USER root
RUN mkdir -p /var/forpdi/files /var/forpdi/pdfs /var/www/html/forpdi/upload \
    && chown -R jboss:jboss /var/forpdi /var/www/html/forpdi
USER jboss

COPY conf/wildfly.cli /tmp/wildfly.cli
RUN /opt/jboss/wildfly/bin/jboss-cli.sh --file=/tmp/wildfly.cli \
    && rm -rf /opt/jboss/wildfly/standalone/configuration/standalone_xml_history
COPY --from=build /usr/app/target/plataforma-for.war /opt/jboss/wildfly/standalone/deployments/

ENV TZ=America/Sao_Paulo
# Endereço que as tarefas agendadas usam para chamar a própria aplicação.
ENV SYS_INTERNALURL=http://localhost:8080/plataforma-for/
ENV JBOSS_JAVA_SIZING="-Xms128m -Xmx1024m -XX:MaxMetaspaceSize=512m"
ENV PREPEND_JAVA_OPTS="-Duser.language=pt -Duser.country=BR"

VOLUME ["/var/forpdi", "/var/www/html/forpdi/upload"]

EXPOSE 8080
