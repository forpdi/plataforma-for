
import "forpdi/jsx/core/globals.js";
import "forpdi/css/open-sans.css";
import "forpdi/css/animate.css";
import "forpdi/css/html5-boilerplate/normalize.css";
require("forpdi/css/html5-boilerplate/main.css");
require("forpdi/sass/materialdesignicons/_materialdesignicons.scss");
require("forpdi/jsx/core/Themes.jsx");
require("forpdi/css/bootstrap.reset.css");
require("forpdi/css/daterangepicker.css");

require("jquery");
require("blueimp-file-upload/js/jquery.iframe-transport.js")
require("blueimp-file-upload");
// Só os componentes que as telas usam. O Bootstrap 3 não terá correção para o botão, o carrossel e as dicas de contexto
// (CVE-2024-6485, CVE-2024-6484 e CVE-2025-1647).
require("bootstrap/js/transition");
require("bootstrap/js/dropdown");
require("bootstrap/js/modal");
require("forpdi/jsx/vendor/daterangepicker.js");
require("forpdi/jsx/vendor/FPDIRichText.jsx");
require("forpdi/jsx/AppSetup.jsx");
