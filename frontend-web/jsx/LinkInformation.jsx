import React from "react";
import string from "forpdi/jsx/core/util/string.js";


export default React.createClass({
    render() {
        return (
            <div>
                <a href="https://forpdi.org/" target="_blank" rel="noopener noreferrer">
                    <span className ="fpdi-nav-label fontSize12"> Portal ForPDI </span>
                </a>
                <br />
                <a href="https://forpdi.org/metodologia.php" target="_blank" rel="noopener noreferrer">
				    <span className ="fpdi-nav-label fontSize12"> Download do Livro </span>
                </a>
                <a href="https://www.youtube.com/channel/UC1DP0ZGoTm0OlX-vOc-Ns5Q/videos" target="_blank" rel="noopener noreferrer">
				    <span className ="fpdi-nav-label fontSize12"> Capacitação </span>
                </a>
                <a href="https://forpdi.org/manual.pdf" target="_blank" rel="noopener noreferrer">
				    <span className ="fpdi-nav-label fontSize12"> Manual do usuário </span>
                </a>
            </div>
        );
    }
});