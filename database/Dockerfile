# Banco de dados da Plataforma FOR: o MySQL 8.4, que na primeira vez traz sozinho os dados das versões
# anteriores, gravados pelo MySQL 5.7. O 5.7 vem junto só para ler esses dados, sem rede.
FROM --platform=linux/amd64 mysql:5.7.44@sha256:4bc6bc963e6d8443453676cae56536f4b8156d78bae03c0145cbe47c2aad73bb AS mysql57

RUN mkdir -p /mysql57/lib /mysql57/share \
    && cp /usr/sbin/mysqld /usr/bin/mysqldump /mysql57/ \
    && cp -r /usr/share/mysql/english /usr/share/mysql/charsets /mysql57/share/ \
    && ldd /usr/sbin/mysqld /usr/bin/mysqldump | grep -oE '/lib64/[^ ]+' | sort -u | xargs -I{} cp -L {} /mysql57/lib/


FROM mysql:8.4.13.1@sha256:32e5836cf9530d670b55a27114f647c7d6bca27efacb87b47f83b41e7362c378

# Correções de segurança que a imagem de base ainda não tem. O repositório da Oracle guarda todas as versões.
RUN microdnf -y upgrade glib2-2.68.4-29.el9_9.2 glibc-2.34-290.0.1.el9_9.3 glibc-common-2.34-290.0.1.el9_9.3 \
        glibc-minimal-langpack-2.34-290.0.1.el9_9.3 gnupg2-2.3.3-6.el9_9 gnutls-3.8.10-10.el9_9 libxml2-2.9.13-18.el9_9.2 \
        libzstd-1.5.5-1.el9_9.1 zstd-1.5.5-1.el9_9.1 openssl-3.5.10-1.0.1.el9_9 openssl-libs-3.5.10-1.0.1.el9_9 \
        rpm-4.16.1.3-45.0.1.el9_9 rpm-libs-4.16.1.3-45.0.1.el9_9 shadow-utils-4.9-17.el9_9.1 sqlite-libs-3.34.1-13.el9_9 \
        systemd-libs-252-79.0.2.el9_9.4 \
    && microdnf clean all

COPY --from=mysql57 /mysql57 /opt/mysql57
COPY forpdi.cnf /etc/mysql/conf.d/
COPY dados-anteriores.sh /docker-entrypoint-initdb.d/
COPY entrada.sh /usr/local/bin/

# A imagem criaria um atalho em /var/lib/mysql, e o MySQL 5.7 não inicia em uma pasta que não esteja vazia.
RUN sed -i "s/^mysql_socket_fix() {$/&\n\treturn 0/" /usr/local/bin/docker-entrypoint.sh \
    && grep -A1 "^mysql_socket_fix() {$" /usr/local/bin/docker-entrypoint.sh | grep -q "return 0"

# O root não tem senha (veja o entrada.sh). O valor só evita que uma rotina com -p"$MYSQL_ROOT_PASSWORD" pare para pedi-la.
ENV MYSQL_DATABASE=plataformafor MYSQL_ROOT_HOST=localhost MYSQL_ROOT_PASSWORD=sem-uso

# /var/lib/mysql é o volume das versões anteriores. Os arquivos delas não são alterados: servem para voltar atrás.
VOLUME ["/var/lib/forpdi-banco", "/var/lib/forpdi-segredos"]

ENTRYPOINT ["entrada.sh"]
CMD ["mysqld"]
