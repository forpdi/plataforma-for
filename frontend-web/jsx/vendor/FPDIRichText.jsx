
import 'react-quill/dist/quill.snow.css';

import React from 'react';
import ReactQuill, { Quill } from 'react-quill';
import sanitizeClipboard from "forpdi/jsx/vendor/sanitizeClipboard.js";
import { sanitizeHtml } from 'forpdi/jsx/core/util/Html.js';

sanitizeClipboard(Quill, sanitizeHtml);

export default React.createClass({
    contextTypes: {
        toastr: React.PropTypes.object.isRequired
    },
    getInitialState(){
        return {
			value: sanitizeHtml(this.props.defaultValue),
        }
    },

    onChange(content, delta, source, editor){
		var length = editor.getLength();
        if(length > this.props.maxLength){
            this.context.toastr.addAlertError("Limite de "+this.props.maxLength+" caracteres atingido!");
        } else {
			this.setState({
				value: content,
			});
		}
		//this.props.changeValue(content)
    },
    render(){

		//const toolbarId = `${this.props.id}-toolbar`;

        return (
            <div>
                <ReactQuill
					name="Quill"
					onChange={this.onChange}
					value={this.state.value || ''}
					ref={(c) => { this.quill = (c && c.editor) || this.quill; }}
					modules = {{
						toolbar: [
						[{ 'font': [] }],
						[{ 'header': [1, 2, 3, 4, 5, 6, false] }],, // custom button values
						['bold', 'italic', 'underline','strike',],   // toggled buttons
						[{ 'color': [] }, { 'background': [] }],          // dropdown with defaults from theme
						[{ 'align': [] }],
						[{'list': 'ordered'}, {'list': 'bullet'}, {'indent': '-1'}, {'indent': '+1'}], // outdent/indent
						['link', 'image'],

						['blockquote', 'code-block'],
						['clean'],										// remove formatting button
						[{ 'script': 'sub'}, { 'script': 'super' }],      // superscript/subscript
						[{ 'direction': 'rtl' }],                         // text direction
					  ]
					  }}
				/>
		    </div>
        );
    }
});
