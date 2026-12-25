FROM maven:3.10.0-eclipse-temurin-17@sha256:7d92f4b97ceca94699c70dfe41e186115de1a9e34dd50413ab3f96ce32bc60ec AS build

WORKDIR /usr/app
COPY . .
COPY conf/docker.dev.properties prd.properties
# Os testes rodam sem o prd.properties, para que as configurações de quem instala não os afetem.
# --strict-checksums recusa arquivos que não conferem com o publicado no Maven Central.
RUN mvn -B -ntp --strict-checksums -f libs/pom.xml clean install \
    && mvn -B -ntp --strict-checksums clean test \
    && mvn -B -ntp --strict-checksums clean package -P prd -DskipTests


FROM quay.io/wildfly/wildfly:42.0.1.Final-jdk25@sha256:45c931977da6caa8737508b2dbd83df2c6011a08b0e3b9ae43b1e9b7e70d9ae7

USER root
# Correções de segurança que a imagem de base ainda não tem, do repositório oficial da Red Hat e com a assinatura conferida.
# O endereço de cada versão continua no ar depois que sai outra, então o build não muda nem quebra.
COPY conf/pacotes.txt /tmp/pacotes.txt
RUN repositorio=https://cdn-ubi.redhat.com/content/public/ubi/dist/ubi10/10/$(uname -m)/baseos/os/Packages \
    && sed -E "/noarch$/! s/$/.$(uname -m)/; s|^(.)(.*)$|$repositorio/\1/\1\2.rpm|" /tmp/pacotes.txt > /tmp/enderecos.txt \
    && rpm --import /etc/pki/rpm-gpg/RPM-GPG-KEY-redhat-release \
    && rpm -Uvh --define "_pkgverify_level all" $(cat /tmp/enderecos.txt) \
    && rm /tmp/pacotes.txt /tmp/enderecos.txt
RUN mkdir -p /var/forpdi /var/lib/forpdi /var/www/html/forpdi/upload \
    && chown -R jboss:jboss /var/forpdi /var/lib/forpdi /var/www/html/forpdi
USER jboss

COPY conf/wildfly.cli /tmp/wildfly.cli
RUN /opt/jboss/wildfly/bin/jboss-cli.sh --file=/tmp/wildfly.cli \
    && rm -rf /opt/jboss/wildfly/standalone/configuration/standalone_xml_history
COPY --from=build /usr/app/target/plataforma-for.war /opt/jboss/wildfly/standalone/deployments/

COPY conf/entrada.sh /usr/local/bin/

ENV TZ=America/Sao_Paulo
# Endereço que as tarefas agendadas usam para chamar a própria aplicação.
ENV SYS_INTERNALURL=http://localhost:8080/plataforma-for/
ENV JBOSS_JAVA_SIZING="-Xms128m -Xmx1024m -XX:MaxMetaspaceSize=512m"
ENV PREPEND_JAVA_OPTS="-Duser.language=pt -Duser.country=BR"
# As mesmas configurações padrão das versões anteriores, que também aceitam os nomes antigos (smtp.host).
ENV SMTP_HOST=localhost SMTP_PORT=25 SMTP_SSL=false SMTP_TLS=false
ENV SMTP_FROM_NAME=ForPDI SMTP_FROM_EMAIL=noreply@forpdi.org

# /var/forpdi é o volume das versões anteriores. O /var/lib/forpdi não entra aqui: sem nome, ele se perderia.
VOLUME ["/var/forpdi", "/var/www/html/forpdi/upload"]

EXPOSE 8080 8009

ENTRYPOINT ["entrada.sh"]
CMD ["/opt/jboss/wildfly/bin/standalone.sh", "-b", "0.0.0.0"]
