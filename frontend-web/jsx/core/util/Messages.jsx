
import $ from 'jquery';
import S from "forpdi/jsx/core/util/string.js";
import React from 'react';
import ReactDOM from 'react-dom';
import UserSession from 'forpdi/jsx/core/store/UserSession.jsx';
import _ from 'underscore';
import permissionTypes from "forpdi/jsx/planning/enum/PermissionsTypes.json";

const PropTypes = React.PropTypes;

const EditMessagePopover = React.createClass({
	getInitialState() {
		return {
			hidden: true,
			text: '',
			messageKey: null,
			top: -500,
			left: -200,
			messageComponent: null,
		};
	},
	show(key, text, x, y, component) {
		this.setState({
			hidden: false,
			text: text,
			messageKey: key,
			top: y,
			left: x,
			messageComponent: component,
		});
	},
	submit(event) {
		event.preventDefault();
		var text = S(this.refs['text'].value);
		if (text.isEmpty()) {
			return;
		}
		const { messageKey, messageComponent } = this.state;
		$.ajax({
			url: BACKEND_URL+"company/messages",
			method: "POST",
			contentType: 'application/json',
			dataType: 'json',
			data: JSON.stringify({
				key: messageKey,
				value: text.s,
			}),
			success() {
				Messages._messages[messageKey] = text.s;
				messageComponent.updateText(text.s);
			},
			error() {
				messageComponent.context.toastr.addAlertError("Não foi possível alterar o texto.");
			},
		});
		this.setState(this.getInitialState());
	},
	dismiss(event) {
		event.preventDefault();
		this.setState(this.getInitialState());
	},

	componentDidMount() {
		var me = this;
		$(document).ready(function(){
	  		$("#message-edit-container").click(function(e){
				var e=window.event||e;
				e.stopPropagation();
			});
			$(document).click(function(e){
	    		me.setState({
	    			hidden: true,
					text: '',
					messageKey: null,
					top: -500,
					left: -200,
					messageComponent: null
	    		})
			});
		});
	},

	render() {

		if (this.state.hidden) {
			return <div />;
		}

		return (<div ref='main' className="fpdi-message-edit-popup"
			style={{top: this.state.top+"px", left: this.state.left+"px"}}>
			<p>Editar este texto:</p>
			<form onSubmit={this.submit}>
				<div className="form-group">
					<input key={this.state.messageKey} className="form-control" defaultValue={this.state.text} ref="text" />
				</div>
				<div className="form-group row">
					<div className="col col-sm-6">
						<button type="submit" className="btn btn-sm btn-block btn-success">
							<span className="mdi mdi-check marginBottom5" />
						</button>
					</div>
					<div className="col col-sm-6">
						<button className="btn btn-sm btn-block btn-danger" onClick={this.dismiss}>
							<span className="mdi mdi-close marginBottom5" />
						</button>
					</div>
				</div>
			</form>
		</div>);
	},
});

let el = document.getElementById("message-edit-container");
if (!el) {
	el = document.createElement("div");
	el.id = "message-edit-container";
	el.class = "fpdi-message-edit";
	document.getElementsByTagName("body")[0].appendChild(el);
}
const EditCt = ReactDOM.render(<EditMessagePopover />, el);

const EditableMessage = React.createClass({
	contextTypes: {
		accessLevel: React.PropTypes.number,
		accessLevels: React.PropTypes.object,
		permissions: React.PropTypes.array,
		roles: React.PropTypes.object,
		toastr: React.PropTypes.object
	},
	propTypes: {
		className: PropTypes.string,
		messageKey: PropTypes.string.isRequired,
		text: PropTypes.string.isRequired,
	},
	getInitialState() {
		return {
			text: this.props.text,
		};
	},
	onContextMenu(event) {
		// permissao de editar do forpdi como default
		const permission = this.props.permission || permissionTypes.EDIT_MESSAGES_PERMISSION;
		if (this.context.roles.ADMIN ||
				_.contains(this.context.permissions, permission)) {
			event.preventDefault();
			EditCt.show(this.props.messageKey, this.state.text,
				event.clientX, event.clientY, this);
		}
	},
	updateText(text) {
		this.setState({text: text});
	},
	render() {
		return (<span className={this.props.className} onContextMenu={this.onContextMenu}>
			{this.state.text}
		</span>);
	},
});

var Messages = {
	_messages: null,
	get(key) {
		if (typeof this._messages === 'undefined') {
			console.error("The system messages are not loaded.");
			return "!!!ERROR!!!";
		}
		if (typeof this._messages[key] === 'undefined') {
			console.warn("Undefined message key:",key);
			return "???"+key+"???";
		}
		return this._messages[key];
	},
	getEditable(key, containerClassName, permission) {
		var msg = this.get(key);
		return <EditableMessage
			messageKey={key}
			text={msg}
			className={containerClassName}
			permission={permission}
		/>;
	},
};

if (typeof EnvInfo === 'object') {
	Messages._messages = EnvInfo.messages;
} else {
	$.ajax({
		url: BACKEND_URL+"messages",
		method: "GET",
		dataType: 'json',
		success(data) {
			Messages._messages = data;
		},
		failure(opts) {
			console.error("Failure when loading system messages asynchrounously:\n", opts);
		}
	});
}

export default Messages;
