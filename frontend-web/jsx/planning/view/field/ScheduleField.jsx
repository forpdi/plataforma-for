
import React from "react";

import LoadingGauge from "forpdi/jsx/core/widget/LoadingGauge.jsx";
import Modal from "forpdi/jsx/core/widget/Modal.jsx";

import ScheduleStore from "forpdi/jsx/planning/store/Schedule.jsx";

import DatePicker from 'react-datepicker';
import 'react-datepicker/dist/react-datepicker.css';
import PermissionsTypes from "forpdi/jsx/planning/enum/PermissionsTypes.json";
import moment from 'moment';
import _ from "underscore";
import Validation from 'forpdi/jsx/core/util/Validation.jsx';
import Messages from "forpdi/jsx/core/util/Messages.jsx";

//import Toastr from 'toastr';

var Validate = Validation.validate;

export default React.createClass({
	contextTypes: {
		toastr: React.PropTypes.object.isRequired,
		accessLevel: React.PropTypes.number.isRequired,
        accessLevels: React.PropTypes.object.isRequired,
        permissions: React.PropTypes.array.isRequired,
        roles: React.PropTypes.object.isRequired,
        planMacro: React.PropTypes.object.isRequired
	},

	getDefaultProps() {
		return {
			fieldDef: {
				type: "text",
				name: "input-"+Date.now(),
				label: '',
				placeholder: '',
				value: null,
				onChange: null,
				helpBox: null,
				undeletable: false,
				alterable: false,
				editing: false,
			}
		};
	},

	getInitialState() {
		return {
			schedule: this.props.data,
			title: this.props.title,
			loading: false
		};
	},

	newSchedule(evt){
    	this.setState({
    		adding: true,
    		hide: false,
    		editingScheduleID: 0,
    		initDate: null,
    		endDate: null
    	});
	},

	componentDidMount()	{
		this.setState({
    		adding: false,
    	});
    	ScheduleStore.on('scheduleSaved', this.onResponse.bind(this, "label.success.informationSaved"), this);
    	ScheduleStore.on("scheduleUpdated", this.onResponse.bind(this, "label.success.scheduleEdit"), this);
    	ScheduleStore.on("scheduleDeleted", this.onResponse.bind(this, "label.success.deletion"), this);
	},

	/** A resposta chega a todos os cronogramas da tela. */
	onResponse(message, response) {
		if (!response.data) {
			if (this.waiting) {
				this.waiting = false;
				this.setState({ loading: false });
				this.context.toastr.addAlertError((response.responseJSON || {}).message || Messages.get("label.form.error"));
			}
			return;
		}
		const row = response.data;
		if (row.scheduleId != this.state.schedule.id) {
			return;
		}
		this.waiting = false;
		const rows = this.state.schedule.scheduleInstances;
		const position = _.findIndex(rows, ({ id }) => id == row.id);
		if (row.deleted) {
			position >= 0 && rows.splice(position, 1);
		} else {
			rows.splice(position >= 0 ? position : rows.length, 1, row);
		}
		this.setState({ loading: false });
		this.cancelNewSchedule();
		this.context.toastr.addAlertSuccess(Messages.get(message));
	},

	send(dispatch) {
		if (!this.waiting) {
			dispatch();
			this.waiting = true;
		}
	},

	/** O valor da linha nesta coluna. As colunas excluídas deixam valores, por isso a posição não serve. */
	valueOf(row, structure) {
		const found = _.find(row.scheduleValues, ({ scheduleStructure }) => scheduleStructure.id == structure.id);
		return found && found.value != null ? found.value : "";
	},

	componentWillUnmount() {
		ScheduleStore.off(null, null, this);
	},

	acceptNewSchedule(){
		var validation = Validate.validationNewSchedule(this.refs, this.state);

		if (validation.boolMsg) {
			//Toastr.remove();
 			//Toastr.error(msg);
			this.context.toastr.addAlertError(validation.msg);
 			return;
		}

		const scheduleValues = this.state.schedule.scheduleStructures.map((structure, idx) => ({
			value: this.refs['schedValue' + idx].value,
			scheduleStructure: {
				id: structure.id
			}
		}));
		var scheduleInstance = {
			description:  validation.desc,
			begin: validation.initDate,
			end:  validation.endDate,
			periodicity: validation.peri,
			scheduleValues: scheduleValues,
			scheduleId: this.state.schedule.id
		};
		this.send(() => this.props.newFunc(scheduleInstance));
	},

	deleteSchedule(id){

		Modal.deleteConfirm(() => {
			Modal.hide();
			this.send(() => {
				this.setState({
					loading: true
				});
				ScheduleStore.dispatch({
					action: ScheduleStore.ACTION_DELETE,
					data: {
						id: id
					}
				});
			});
		});
	},


	acceptEditSchedule(id){
		var validation = Validate.validationEditSchedule(this.refs, this.state);


		if (validation.boolMsg) {
			//Toastr.remove();
 			//Toastr.error(msg);
			this.context.toastr.addAlertError(validation.msg);
 			return;
		}

		const scheduleValues = this.state.schedule.scheduleStructures.map((structure, idx) => ({
			value: this.refs['scheduleValueEdit' + idx].value,
			scheduleStructure: {
				id: structure.id
			}
		}));
		var scheduleInstance = {
			id: id,
			description: validation.desc,
			begin:  validation.initDate,
			end:  validation.endDate,
			periodicity:  validation.peri,
			scheduleValues: scheduleValues,
			scheduleId: this.state.schedule.id
		};
		this.send(() => this.props.newFunc(scheduleInstance));
	},

	editSchedule(id) {
		const row = _.find(this.state.schedule.scheduleInstances, row => row.id == id);
		this.setState({
			adding: false,
			editingScheduleID: id,
			initDate: moment(row.begin.split(" ")[0], "DD/MM/YYYY"),
			endDate: moment(row.end.split(" ")[0], "DD/MM/YYYY")
		})
	},

	cancelNewSchedule(){
		this.setState({
    		adding: false,
    		editingScheduleID: 0,
    		initDate: null,
    		endDate: null
    	});
	},

	onKeyUp(evt){
		var key = evt.which;
		if(key == 13) {
			evt.preventDefault();
			return;
		}
	},

	onChangeInit(data){
		this.setState({
			initDate: data
		})
	},
	onChangeEnd(data){
		this.setState({
			endDate: data
		})
	},

	renderNewSchedule(){
		return(
			<tr key='new-schedule'>
				<td></td>
				<td><input type='text' className='budget-field-table' ref="scheduleDescription" onKeyPress={this.onKeyUp}/>
					<div className="formAlertError" ref="formAlertErrorDescription"></div>
				</td>
				<td><DatePicker
					type="datepicker"
					ref='begin'
					className='budget-field-table'
					dateFormat="DD/MM/YYYY"
					selected={this.state.initDate}
					onChange={this.onChangeInit}
					placeholderText="DD/MM/AAAA"
					showYearDropdown
					/>
					<div className="formAlertError" ref="formAlertErrorBegin"></div>
				</td>
				<td><DatePicker
					type="datepicker"
					ref='end'
					className='budget-field-table'
					dateFormat="DD/MM/YYYY"
					selected={this.state.endDate}
					onChange={this.onChangeEnd}
					placeholderText="DD/MM/AAAA"
					showYearDropdown
					/>
					<div className="formAlertError" ref="formAlertErrorEnd"></div>
				</td>
				{this.state.schedule.periodicityEnable ?
					<td><input type='text' className='budget-field-table' ref="schedulePeriodicity" onKeyPress={this.onKeyUp}/>
						<div className="formAlertError" ref="formAlertErrorPeriodicity"></div>
					</td>
				: <td></td>}
				{this.state.schedule.scheduleStructures.length >0 ?
					this.state.schedule.scheduleStructures.map((model, idx) => {
						return(
							<td key={"value-"+idx}><input type='text' className='budget-field-table' ref={"schedValue"+idx} onKeyPress={this.onKeyUp}/>
								<div className="formAlertError" ref={"formAlertError"+idx}></div>
							</td>
						);
					})
				: <td></td>}
				<td>
                    <div className='displayFlex'>
                       	<span className='mdi mdi-check accepted-budget' onClick={this.acceptNewSchedule} title={Messages.get("label.submitLabel")}></span>
                      	<span className='mdi mdi-close reject-budget' onClick={this.cancelNewSchedule} title={Messages.get("label.cancel")}></span>
                   	</div>
	            </td>
			</tr>
		);
	},

	hideFields() {
		this.setState({
			hide: !this.state.hide
		})
	},

	renderScheduleField(edit, model, idx){
		if(edit){
			return this.renderEditSchedule(model,idx);
		} else {
			return (
				<tr key={"schedule-"+model.id}>
					<td>{model.number}</td>
					<td>{model.description}</td>
					<td>{model.begin.split(" ")[0]}</td>
					<td>{model.end.split(" ")[0]}</td>
					{this.state.schedule.periodicityEnable ?
						<td>{model.periodicity}</td>
					: <td></td>}
					{this.state.schedule.scheduleStructures.length >0 ?
						this.state.schedule.scheduleStructures.map(structure => (
							<td key={"scheduleValue-"+structure.id}>{this.valueOf(model, structure)}</td>
						))
					: <td></td>}

					{(this.context.roles.MANAGER || _.contains(this.context.permissions,
						PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get('archived')?
						<td className="edit-budget-col floatRight scheduleRenderIcons">
							<span className="mdi mdi-pencil" onClick={this.editSchedule.bind(this,model.id)}/>
							<span className="mdi mdi-delete" onClick={this.deleteSchedule.bind(this,model.id)}/>
						</td>
					: <td></td>}
				</tr>
			);
		}
	},

	renderEditSchedule(model,idx){
		return(
			<tr key={"schedule-edit-"+model.id}>
				<td>{model.number}</td>
				<td><input type='text' ref='descriptionEdit' className='budget-field-table' defaultValue={model.description} />
					<div className="formAlertError" ref="formAlertErrorDescriptionEdit"></div>
				</td>
				<td><DatePicker
					type="datepicker"
					ref='begin'
					className='budget-field-table'
					dateFormat="DD/MM/YYYY"
					selected={this.state.initDate}
					onChange={this.onChangeInit}
					placeholderText="DD/MM/AAAA"
					showYearDropdown
					/>
					<div className="formAlertError" ref="formAlertErrorBeginEdit"></div>
				</td>
				<td><DatePicker
					type="datepicker"
					ref='end'
					dateFormat="DD/MM/YYYY"
					selected={this.state.endDate}
					onChange={this.onChangeEnd}
					placeholderText="DD/MM/AAAA"
					showYearDropdown
					/>
					<div className="formAlertError" ref="formAlertErrorEndEdit"></div>
				</td>
	            {this.state.schedule.periodicityEnable ?
					<td><input type='text' ref='periodicityEdit' className='budget-field-table' defaultValue={model.periodicity} onKeyPress={this.onKeyUp}/>
						<div className="formAlertError" ref="formAlertErrorPeriodicityEdit"></div>
					</td>
				: <td></td>}
				{this.state.schedule.scheduleStructures.length >0 ?
					this.state.schedule.scheduleStructures.map((structure, idx) => (
						<td key={'value-'+structure.id}><input type='text' ref={'scheduleValueEdit'+idx} className='budget-field-table' defaultValue={this.valueOf(model, structure)} onKeyPress={this.onKeyUp}/></td>
					))
				: <td></td>}
				<td className="edit-budget-col floatRight scheduleRenderIcons">
	               	<span className='mdi mdi-check accepted-budget' onClick={this.acceptEditSchedule.bind(this,model.id)} title={Messages.get("label.submitLabel")}></span>
	              	<span className='mdi mdi-close reject-budget' onClick={this.cancelNewSchedule} title={Messages.get("label.cancel")}></span>
		        </td>
			</tr>
		);
	},

	edit(){
		this.setState({
			editing: true
		});
	},

	cancelEditing(){
		this.setState({
			editing: false
		});
	},

	confirmEdit(){
		if(this.refs['edit-input'].value.trim() != ""){
			this.props.editFunc(this.refs['edit-input'].value, this.props.index);
			this.state.title = this.refs['edit-input'].value;
			this.cancelEditing();
		}else{
			this.context.toastr.addAlertError(Messages.get("label.error.completeSchedule"));
		}
	},

	renderEditTitle(){
		return(
			<div className="panel-heading attribute-input-opts">
			<div className="edit-section-attribute">
				<input defaultValue={this.props.fieldDef.label == "" ? this.state.title : this.props.fieldDef.label} className="edit-section-attribute-input" ref="edit-input"/>
				<div className=' displayFlex'>
                   	<span className='mdi mdi-check accepted-budget' onClick={this.confirmEdit} title={Messages.get("label.submitLabel")}></span>
                  	<span className='mdi mdi-close reject-budget' onClick={this.cancelEditing} title={Messages.get("label.cancel")}></span>
               	</div>
			</div>
			</div>
		);
	},

	render(){
		if (this.state.loading) {
			return <LoadingGauge />;
		}
		return(
			<div className="panel panel-default panel-margins">
				{!!this.state.editing ? this.renderEditTitle()
				:
				<div className="panel-heading displayFlex attribute-input-opts">
					<b className="budget-title" ref="titleSchedule">{this.state.title}</b>
					{!!this.props.isDocument ? ((this.context.roles.MANAGER || _.contains(this.context.permissions,
													PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get('archived') ?
					<span className="mdi mdi-pencil attribute-input-edit atribute-input-edit-schedule inner"
					title={Messages.get("label.title.changeField")} onClick={this.edit}/> :"") : ""}
					{(this.state.adding)?
						"":
					<div className="budget-btns">
					{(this.context.roles.MANAGER || _.contains(this.context.permissions,
						PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get('archived') ?
						<button type="button" className="btn btn-primary budget-new-btn" onClick={this.newSchedule}>{Messages.get("label.new")}</button>
					:""}
						<span  className={(this.state.hide)?("mdi mdi-chevron-right marginLeft15"):("mdi mdi-chevron-down marginLeft15")}  onClick={this.hideFields}/>
					</div>}
				</div>
				}
				<table className="budget-field-table table">
					<thead>
						<tr>
							<th>#</th>
							<th>{Messages.getEditable("label.activity","fpdi-nav-label")}</th>
							<th>{Messages.getEditable("label.begin","fpdi-nav-label")}</th>
							<th>{Messages.getEditable("label.end","fpdi-nav-label")}</th>
							{this.state.schedule.periodicityEnable ? <th>{Messages.getEditable("label.title.periodicity","fpdi-nav-label")}</th> : <th></th>}
							{this.state.schedule.scheduleStructures.length >0 ?
								this.state.schedule.scheduleStructures.map((model, idx) => {
									return(
										<th key={"structure-"+idx}>{model.label}</th>
									);
								})
							: <th></th>}
						</tr>
					</thead>
					<tbody>
						{this.state.adding ? this.renderNewSchedule() : undefined}
						{!this.state.hide ? this.state.schedule.scheduleInstances.map((model, idx) => {
							return this.renderScheduleField((model.id == this.state.editingScheduleID),model,idx);
						}) : <th></th>}
					</tbody>
				</table>
			</div>
		);
	}

});
