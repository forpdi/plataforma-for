import React from "react";
import {Link} from 'react-router';

import _ from "underscore";
import UserStore from "forpdi/jsx/core/store/User.jsx";
import Messages from "forpdi/jsx/core/util/Messages.jsx";
import currentOption from "forpdi/jsx/core/widget/form/currentOption.jsx";
import LoadingGauge from "forpdi/jsx/core/widget/LoadingGauge.jsx";
import Modal from "forpdi/jsx/core/widget/Modal.jsx";
import TableStore from "forpdi/jsx/planning/store/TableFields.jsx";
import AttributeTypes from 'forpdi/jsx/planning/enum/AttributeTypes.json';
import PermissionsTypes from "forpdi/jsx/planning/enum/PermissionsTypes.json";
import AttributeInput from "forpdi/jsx/planning/widget/attributeForm/AttributeInput.jsx";
import Validation from 'forpdi/jsx/core/util/Validation.jsx';

var numeral = require('numeral');
var NewFieldValidation = Validation.validate;

/** O servidor não envia valores vazios. */
const withComma = value => value == null ? "" : String(value).replace(".", ",");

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
			tableFields: this.props.data,
			title: this.props.title,
			loading: false,
			totalField: null,
			totalCountFields: [],
			typed: {}, // as datas e os totais, que não ficam nos campos
			users: []
		};
	},

	newTable(evt){
    	this.setState({
    		adding: true,
    		hide: false,
    		editingId: undefined,
    		typed: {}
    	});
	},

	onKeyUp(evt){		
		var key = evt.which;
		if(key == 13) {
			evt.preventDefault();
			return;
		}
	},

	componentDidMount()	{
		this.setState({
    		adding: false,
    	});
    	TableStore.on('tableSaved', this.onResponse.bind(this, "label.success.informationSaved"), this);
    	TableStore.on("tableUpdated", this.onResponse.bind(this, "label.success.edited"), this);
    	TableStore.on("tableDeleted", this.onResponse.bind(this, "label.success.deletion"), this);

		UserStore.on("retrieve-user", (model) => {
			this.setState({
				loading: false,
				users: model.data,
				totalUsers:model.total
			});
		},this)

		UserStore.dispatch({
			action: UserStore.ACTION_RETRIEVE_USER,
			data: {
				page: 1,
				pageSize: 50
			}
		});
	},

	/** A resposta chega a todas as tabelas da tela. */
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
		if (row.tableFieldsId != this.state.tableFields.id) {
			return;
		}
		this.waiting = false;
		const rows = this.state.tableFields.tableInstances;
		const position = _.findIndex(rows, ({ id }) => id == row.id);
		if (row.deleted) {
			position >= 0 && rows.splice(position, 1);
		} else {
			rows.splice(position >= 0 ? position : rows.length, 1, row);
		}
		this.setState({ loading: false });
		this.cancelNewTable();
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
		const found = _.find(row.tableValues, ({ tableStructure }) => tableStructure.id == structure.id);
		return found && found.value;
	},

	cancelNewTable(){
		this.setState({
    		adding: false,
    		editingId: undefined,
    		typed: {}
    	});
	},

	componentWillUnmount() {
		TableStore.off(null, null, this);
		UserStore.off(null, null, this);
	},

	/** O que foi preenchido em cada coluna. O seletor de data só guarda o valor em "typed". */
	readValues(prefix) {
		return this.state.tableFields.tableStructures.map((model, idx) => {
			const field = this.refs[prefix + idx];
			const value = typeof field.getValue == 'function' ? field.getValue() : field.value;
			return {
				value: value === undefined ? field.props.fieldDef.value : value,
				tableStructure: {
					id: model.id,
					optionsField: model.optionsField && model.optionsField.length>0 ? 
								  model.optionsField : undefined, //insere as opções do selectBox no campo a ser salvo. Se remover isto o selectbox vira input
					type: model.type
				}
			};
		});
	},

	acceptNewTable(){
		const tableValues = this.readValues("tabValue").map(item => _.extend(item, { value: item.value || undefined }));

		if(NewFieldValidation.tableNewInstanceValidate(tableValues)) { 
			var tableInstance = {
				tableValues: tableValues,
				tableFieldsId: this.state.tableFields.id
			};			
			this.send(() => this.props.newFunc(tableInstance));
		} else {
			this.state.tableFields.tableStructures.forEach((model, idx) => {
				const field = document.getElementById("field-" + model.label);
				if (field) { // as colunas de opção não têm esse campo
					field.className = field.value == "" ? "form-control borderError" : "form-control";
				}
			});

			this.context.toastr.addAlertError(Messages.get("label.error.completeAllFields"));
		}
	},

	deleteTable(id){
		var msg = Messages.get("label.generalDeleteConfirmation");
		
		Modal.confirmCancelCustom(() => {
			Modal.hide();
			this.send(() => {
				this.setState({
					loading: true
				});
				TableStore.dispatch({
					action: TableStore.ACTION_DELETE,
					data: {
						id: id
					}
				});
			});
		},msg,()=>{Modal.hide()});
	},

	acceptedEditTable(){
		const tableValues = this.readValues("edit-tabValue");
		if(!NewFieldValidation.tableNewInstanceValidate(tableValues)){
			this.context.toastr.addAlertError(Messages.get("label.error.completeAllFields"));
			return;
		}
		var tableInstance = {
			id: this.state.editingId,
			tableValues: tableValues,
			tableFieldsId: this.state.tableFields.id
		};
		
		this.send(() => this.props.newFunc(tableInstance));
	},

	hideFields() {
		this.setState({
			hide: !this.state.hide
		})
	},

	editTable(id){
		this.setState({
			adding: false,
			editingId: id,
			typed: {}
		});
	},

	onChangeDateField(ref, data){
		this.keepTyped(ref, data ? data.format('DD/MM/YYYY') : "");
	},

	keepTyped(ref, value) {
		this.setState({ typed: _.extend({}, this.state.typed, { [ref]: value }) });
	},

	renderEditing(row){
		this.state.totalCountFields = [];		
		return(			
			<tr key={'edit-' + row.id}>
				{this.state.tableFields.tableStructures.length >0 ?
					this.state.tableFields.tableStructures.map((model, idx) => {
						if(model.isInTotal){
							this.state.totalCountFields.push(idx);
						}
						if(model.type == AttributeTypes.TOTAL_FIELD){
							this.state.editTotalField = idx;
						}
						const stored = this.valueOf(row, model);
						const typed = this.state.typed["edit-tabValue"+idx];
						var field = {
							id: model.id,
							label: "",
							name: model.label,
							placeholder: "",
							required: false,
							type: model.type,
							users: this.state.users,
							onChange: (model.type == AttributeTypes.DATE_FIELD ? 
											this.onChangeDateField.bind(this,"edit-tabValue"+idx) :
											model.isInTotal ? this.onEditTotalChange:
											 _.noop),
							value: typed === undefined ? stored : typed,
							editModeValue: withComma(stored)
						};
						
						return(
							<td key={"value-"+idx}>
								{model.optionsField && model.optionsField.length>0 ? (
									<select
										className="budget-field-table"
										name={"edit-tabValue"+idx}
										id={"edit-tabValue"+idx}
										ref={"edit-tabValue"+idx}
										defaultValue={stored}>
											<option key={'field-opt-'}/>
											{currentOption(stored,
												model.optionsField.map(option => option.label))}
											{model.optionsField.map((opt,id) => {
												return (
													<option key={'field-opt-'+idx+'-'+id} value={opt.label} data-placement="right"
													 title={opt.label}>
														{opt.label}
													</option>
												);
											})}
									</select>
								) : (
								<AttributeInput
									id={"edit-tabValue"+idx}
									index={idx}
									fieldDef={field}
									ref={"edit-tabValue"+idx}
									key={field.name}
									undeletable={false}
									deleteFunc={_.noop}
									editFunc={_.noop}
									alterable={false}
									vizualization={false}
									isDocument={true}
									onClick={_.noop}/>
								)}
							</td>
						);
					})
				: ""}
				<td className="edit-budget-col cursorDefault">				
                    <div className='tableFieldIcons'>
                       		<span className='mdi mdi-check accepted-budget' onClick={this.acceptedEditTable} title={Messages.get("label.submitLabel")}></span>
                      		<span className='mdi mdi-close reject-budget' onClick={this.cancelNewTable} title={Messages.get("label.cancel")}></span>
                   	</div>
	            </td>
			</tr>
		);
	},

	onTotalChange(){
		var total = 0;
		var value = 0;
		this.state.totalCountFields.map((model,idx)=>{
			value = this.refs['tabValue'+model].getValue().replace(",",".");
			if(!isNaN(value)){								
				total += Number(value);
			}
		});		
		this.keepTyped('tabValue'+this.state.totalField, total);
	},
	onEditTotalChange(id,i){
		var total = 0;
		var value = 0;
		this.state.totalCountFields.map((model,idx)=>{
			value = this.refs['edit-tabValue'+model].getValue().replace(",",".");
			if(!isNaN(value)){
				total += Number(value);
			}
		});
		this.keepTyped('edit-tabValue'+this.state.editTotalField, total);
	},
	onlyNumber(evt){
 		var key = evt.which;
 		if(key == 13|| key != 46 && (key < 48 || key > 57)) {			
 			evt.preventDefault();
 			return;
 		}
 	},
	onlyNumberPaste(evt){
		var value = evt.clipboardData.getData('Text');
		if (!(!isNaN(parseFloat(value)) && isFinite(value))) {
			evt.preventDefault();
			return;
		}
	},
	renderNewTable(){	
		this.state.totalCountFields = [];
		return(			
			<tr key='new-table'>
				{this.state.tableFields.tableStructures.length >0 ?
					this.state.tableFields.tableStructures.map((model, idx) => {
						if(model.isInTotal){
							this.state.totalCountFields.push(idx);
						}
						if(model.type == AttributeTypes.TOTAL_FIELD){
							this.state.totalField = idx;
						}						
						var field = {
							id: model.id,
							label: "",
							name: model.label,
							placeholder: "",
							required: false,
							type: model.type,
							users: this.state.users,
							onChange: (model.type == AttributeTypes.DATE_FIELD ? 
											this.onChangeDateField.bind(this,"tabValue"+idx) :
											model.isInTotal ? this.onTotalChange :
											 _.noop),
							value: this.state.typed["tabValue"+idx]
						};
						return(
							<td key={"value-"+idx}>
								{model.optionsField && model.optionsField.length>0 ? (
									<select
										className="budget-field-table"
										name={"tabValue"+idx}
										id={"tabValue"+idx}
										ref={"tabValue"+idx}
										>
											<option key={'field-opt-'}></option>
											{model.optionsField.map((opt,id) => {
												return (<option key={'field-opt-'+idx+'-'+id} defaultValue={opt.label} 
													data-placement="right" title={opt.label}>
														{opt.label}</option>);
											})}
									</select>
								) : (
									<AttributeInput
										id={"tabValue"+idx}
										index={idx}
										fieldDef={field}
										ref={"tabValue"+idx}
										key={field.name}
										undeletable={false}
										deleteFunc={_.noop}
										editFunc={_.noop}
										alterable={false}
										vizualization={false}
										isDocument={true}
										onClick={_.noop}/>								
								)}
							</td>
						);
					})
				: ""}
				<td  className="edit-budget-col cursorDefault">
                    <div className='tableFieldIcons'>
                       		<span className='mdi mdi-check accepted-budget' onClick={this.acceptNewTable} title={Messages.get("label.submitLabel")}></span>
                      		<span className='mdi mdi-close reject-budget' onClick={this.cancelNewTable} title={Messages.get("label.cancel")}></span>
                   	</div>
	            </td>
			</tr>
		);
	},

	delete(){
		this.props.deleteFunc(this.props.data.attributeId);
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
			this.context.toastr.addAlertError(Messages.get("label.error.completeNameTable"));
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
					{!!this.props.isDocument ? (((this.context.roles.MANAGER || _.contains(this.context.permissions, 
													PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get("archived")) ?
						<span>
							<span type="submit" className="mdi mdi-delete attribute-input-edit atribute-input-edit-schedule inner"
					 		title={Messages.get("label.title.deleteField")} onClick={this.delete}/>

							<span className="mdi mdi-pencil attribute-input-edit atribute-input-edit-schedule inner" 
							title={Messages.get("label.title.changeField")} onClick={this.edit}/>

						</span> : "") : ""}
					{(this.state.adding)?
						"":
					<div className="budget-btns">
						{(this.context.roles.MANAGER || _.contains(this.context.permissions, 
							PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get("archived") ?
							<button type="button" className="btn btn-primary budget-new-btn" onClick={this.newTable}>Novo</button>
						:""}
						<span  className={(this.state.hide)?("mdi mdi-chevron-right marginLeft15"):("mdi mdi-chevron-down marginLeft15")}  onClick={this.hideFields}/>
					</div>}
				</div>
				}
				{!this.state.hide  ? 
				<table className="budget-field-table table">	
					<thead>
						<tr>
							{this.state.tableFields.tableStructures.length >0 ?
								this.state.tableFields.tableStructures.map((model, idx) => {
									return(
										<th key={"structure-"+idx}>{model.label}</th>
									);
								})
							: ""}
							{(this.context.roles.MANAGER || _.contains(this.context.permissions, 
								PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get("archived") ?
								<th></th>
							: ""}
						</tr>
					</thead>
					<tbody>
						{this.state.adding ? this.renderNewTable() : undefined}
						{!this.state.hide ? this.state.tableFields.tableInstances.map((model, idx) => {
							if(model.id == this.state.editingId){
								return(this.renderEditing(model));
							} else {								
								return(
									<tr key={"tableField-"+model.id}>
										{this.state.tableFields.tableStructures.length >0 ?
											this.state.tableFields.tableStructures.map((tableStructure, id) => {
												const mod = { tableStructure, value: this.valueOf(model, tableStructure) };
												if(mod.tableStructure.type == AttributeTypes.RESPONSIBLE_FIELD){
													const user = _.find(this.state.users, user => user.id == mod.value);
													return (
														<td key={"tableValue-"+id} id={'tableValue'+model.id+'-'+id} ref={'tableValue'+model.id+'-'+id}>
															{user ? user.name : "-"}
														</td>
													);
												} else {
													return(
														<td key={"tableValue-"+id} id={'tableValue'+model.id+'-'+id} ref={'tableValue'+model.id+'-'+id}>
															{mod.tableStructure.type == AttributeTypes.CURRENCY_FIELD ? 
																"R$ "+numeral(mod.value).format('0,0.00') : 
																(mod.tableStructure.type == AttributeTypes.PERCENTAGE_FIELD ? 
																	numeral(mod.value).format('0,0.00') + "%" : 
																	(mod.tableStructure.type == AttributeTypes.NUMBER_FIELD ? withComma(mod.value) :
																	 mod.value)
																)
															}
															
														</td>
													);
												}
											})
										: ""}

										{(this.context.roles.MANAGER || _.contains(this.context.permissions, 
											PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && !this.context.planMacro.get("archived") ?
											<td id={'optionsTable'+model.id} ref={'optionsTable'+model.id} className=" tableFieldIcons edit-budget-col cursorDefault floatRight">
												<span className='mdi mdi-pencil cursorPointer' id={'edit-table-button-'+model.id} ref={'edit-table-button-'+model.id} onClick={this.editTable.bind(this,model.id)} />
												<span className='mdi mdi-delete cursorPointer' id={'delete-table-button-'+model.id} ref={'delete-table-button-'+model.id} onClick={this.deleteTable.bind(this,model.id)} />
											</td>
										:""}
									</tr>
								);
							}
						}) : ""} 
					</tbody>					
				</table>
				: ""}
			</div>
		);
	}

});
