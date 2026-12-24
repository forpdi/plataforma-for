/**
 * Endereços usados por toda a aplicação. Ficam aqui, e não em um script dentro do
 * index.html, para que a página funcione com uma política de segurança de conteúdo
 * (CSP) que proíba scripts embutidos.
 */
window.urlBase = location.origin + location.pathname;
window.apiPath = "plataforma-for/api/";
window.BACKEND_URL = window.urlBase + window.apiPath;
