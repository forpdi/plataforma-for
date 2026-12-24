import _ from 'underscore';
import React from "react";
import { safeUrl } from "forpdi/jsx/core/util/Html.js";
import { fieldKey } from "forpdi/jsx_forrisco/core/util/itemField.js";
import { Link } from "react-router";

import ItemStore from "forpdi/jsx_forrisco/planning/store/Item.jsx";
import PolicyStore from "forpdi/jsx_forrisco/planning/store/Policy.jsx";
import Form from "forpdi/jsx/planning/widget/attributeForm/AttributeForm.jsx";
import LoadingGauge from "forpdi/jsx/core/widget/LoadingGauge.jsx";
import Modal from "forpdi/jsx/core/widget/Modal.jsx";
import Messages from "forpdi/jsx/core/util/Messages.jsx";
import AttributeTypes from 'forpdi/jsx/planning/enum/AttributeTypes.json';
import PermissionsTypes from "forpdi/jsx/planning/enum/PermissionsTypes.json";
import Validation from 'forpdi/jsx_forrisco/core/util/Validation.jsx';
import AttributeInput from 'forpdi/jsx/planning/widget/attributeForm/AttributeInput.jsx';
import FieldItemInput from  'forpdi/jsx_forrisco/planning/view/item/FieldItemInput.jsx'

var VerticalForm = Form.VerticalForm;
var Validate = Validation.validate;


export default React.createClass({
	contextTypes: {
		roles: React.PropTypes.object.isRequired,
		router: React.PropTypes.object,
		toastr: React.PropTypes.object.isRequired,
		permissions: React.PropTypes.array.isRequired,
		tabPanel: React.PropTypes.object,
		policy: React.PropTypes.object.isRequired
	},
	getInitialState() {
		return {
			loading: true,
			itemModel: null,
			fields:[],

			vizualization: false,
			tabPath: this.props.location.pathname,
			undeletable: false,

			//editar
			cancelLabel: "Cancelar",
			submitLabel: "Salvar",
			newField: false,
			newFieldType: null,
			hasPendindField: false,
			length: 0,
			title: Messages.getEditable("label.newItem","fpdi-nav-label"),
		};
	},


	getFields() {
		var fields = [];

		if(typeof this.state.fields === "undefined" || this.state.fields == null){
			fields.push({
				name: "description",
				type: AttributeTypes.TEXT_AREA_FIELD,
				placeholder: "",
				maxLength: 1000,
				label: Messages.getEditable("label.description","fpdi-nav-label"),
				value: this.state.itemModel ? this.state.itemModel.attributes.name : null,
				edit:false
			});
		}else{
			this.state.fields.map((fielditem, index) => {
				fields.push(fielditem)
			})
		}

		return fields;
	},
	getField() {
		var fields;
		fields= {
			name: "description",
			type: AttributeTypes.TEXT_FIELD,
			placeholder: "Título do item",
			maxLength: 100,
			label: "Título",
			value: this.state.itemModel != null ? this.state.itemModel.attributes.name : null,
			edit:false
		}
		return fields;
	},



	/*
	policy-Model
	policy-delete

	risklevel-Model

	item-Model
	item-new
	item-update
	item-delete

	itemfields-Model
	*/
	componentDidMount() {
		var me = this;
		ItemStore.on("retrieveItem", (model) => {
			if(!model.attributes.deleted){
				var fields = [];
				for (var i in model.attributes.fieldItem) {
					var item=model.attributes.fieldItem[i]
					if(!item.deleted){
						fields.push({
							name:item.name+"-"+(i),
							value: item.name,
							label:item.name,
							description: item.description,
							isText:  item.isText,
							type: item.isText ? AttributeTypes.TEXT_AREA_FIELD : AttributeTypes.ATTACHMENT_FIELD,
							edit: false,
							fileLink: item.fileLink
						});
					}
				}

				me.setState({
					itemModel: model,
					title: model.attributes.name,
					vizualization: true,
					loading:false,
					fields: fields
				});

				me.forceUpdate();
				_.defer(() => {this.context.tabPanel.addTab(this.props.location.pathname, model.attributes.name);});

			}else{
				me.setState({
					//model: null,
					title: null,
					vizualization: true
				});
				me.context.tabPanel.removeTabByPath(me.state.tabPath);
			//me.context.router.push("/plan/"+this.props.params.id+"/details/overview");
			}
		}, me);

		ItemStore.on("itemUpdated", (model) => {
			if(model !=null){
				var fields = [];
				var mod = this.state.itemModel;
				mod.attributes.name = model.data.name;
				mod.attributes.description = model.data.description;
				mod.attributes.policy = model.data.policy;

				for (var i in model.data.fieldItem) {
					if(!model.data.deleted){
						fields.push({
							name: model.data.fieldItem[i].name,
							description: model.data.fieldItem[i].description,
							isText:  model.data.fieldItem[i].isText,
							type: model.data.fieldItem[i].isText? AttributeTypes.TEXT_AREA_FIELD : AttributeTypes.ATTACHMENT_FIELD,
							value: model.data.fieldItem[i].name,
							label: model.data.fieldItem[i].name,
							edit: false,
							fileLink: model.data.fieldItem[i].fileLink
						});
					}
				}

				me.setState({
					fields: fields,
					itemModel: mod,
					title: model.data.name,
					vizualization: true,
				});
				me.forceUpdate();

				me.context.toastr.addAlertSuccess(Messages.get("label.successUpdatedItem"));
			}else{
				me.context.toastr.addAlertError(Messages.get("label.errorUpdatedItem"));
			}
		}, me);

		ItemStore.on("newItem", (itemModel) => {
			if (itemModel && itemModel.data) {
				if (this.state.fields.length === 0) {
					me.context.toastr.addAlertSuccess(Messages.get("label.successNewItem"));
					this.context.router.push(`/forrisco/policy/${this.context.policy.id}/item/${itemModel.data.id}`);
				} else {
					this.state.fields.map((fielditem, index) => {
						ItemStore.dispatch({
							action: ItemStore.ACTION_CREATE_FIELD,
							data:{
								item: itemModel.data,
								name: fielditem.value,
								isText: fielditem.type == AttributeTypes.TEXT_AREA_FIELD ? true : false,
								description: fielditem.description,
								fileLink:  fielditem.fileLink
							}
						})
					});

					ItemStore.on("itemField", fieldModel => {
						if (!fieldModel || !fieldModel.data) {
							me.context.toastr.addAlertError(Messages.get("label.errorNewItem"));
							return;
						}
						me.context.toastr.addAlertSuccess(Messages.get("label.successNewItem"));
						this.context.router.push(`/forrisco/policy/${this.context.policy.id}/item/${itemModel.data.id}`);
					}, me);
				}
			} else {
				me.context.toastr.addAlertError(Messages.get("label.errorNewItem"));
			}
		}, me);

		ItemStore.on("itemDeleted", (response) => {
			if (response.success) {
				const hasMinTabsLength = this.context.tabPanel.state.tabs.length <= 1 ? true : false;
				this.context.tabPanel.removeTabByPath(this.props.location.pathname);
				if (hasMinTabsLength) {
					this.context.router.push(`/forrisco/policy/${this.context.policy.id}/item/overview`);
				}
				this.context.toastr.addAlertSuccess("A unidade foi excluída com sucesso.");
			} else {
				this.context.toastr.addAlertError(response.responseJSON.message);
			}
		}, me);

		me.refreshData(me.props, me.context);

	},

	componentWillReceiveProps(newProps, newContext) {

		if (newProps.params.itemId != this.props.params.itemId) {
			this.setState({
				loading: true,
				fields: [],
				tabPath: newProps.location.pathname,
				vizualization: false,
				newField: false,
				newFieldType: null,
				itemModel: null,
				description: null,
				fileData: null,
				title: Messages.getEditable("label.newItem","fpdi-nav-label"),
			});

			this.refreshData(newProps, newContext);
		}
	},

	componentWillUnmount() {
		ItemStore.off(null, null, this);
		PolicyStore.off(null, null, this);
	},


	UpdateLoading(bool){
		this.setState({
			loading: bool,
		});
	},

	refreshData(props, context) {

		if (props.params.policyId && props.params.itemId) {

			if(props.params.itemId){
				ItemStore.dispatch({
					action: ItemStore.ACTION_RETRIEVE_ITEM,
					data: props.params.itemId
				});
			}else{
				this.setState({
					title: Messages.getEditable("label.newItem","fpdi-nav-label"),
					loading: false
				});
			}
		} else {
			_.defer(() => {this.context.tabPanel.addTab(this.props.location.pathname, this.state.title);});
			this.setState({
				title: Messages.getEditable("label.newItem","fpdi-nav-label"),
				loading: false,
			});
		}
	},

	refreshCancel () {
		Modal.hide();
	},

	onCancel() {
		if (this.state.itemModel) {
			this.setState({
				fields: this.savedFields || this.state.fields,
				vizualization: true,
				newField: false,
				hasPendindField: false,
			});
		} else {
			this.context.tabPanel.removeTabByPath(this.props.location.pathname);
		}
	},

	changeVizualization() {
		this.state.fields.map( (fielditem, i) => {
			fielditem.edit=false
		})
		this.savedFields = this.state.fields.map(_.clone);
		this.setState({
			vizualization: false,
		});
	},

	deleteItem() {
		var me = this;
			var msg = "Você tem certeza que deseja excluir esse item?"
			Modal.confirmCustom(() => {
				Modal.hide();
				ItemStore.dispatch({
					action: ItemStore.ACTION_DELETE,
					data: me.state.itemModel.id
				});
			},msg,me.refreshCancel);
	},

	tweakNewField() {
		this.state.fields.map( (fielditem, i) => {
			fielditem.edit=false
		})
		this.setState({
			newField: !this.state.newField,
			newFieldType: null
		});
	},

	reset(){
		this.setState({
			newField: false,
			newFieldType: null,
			description: null,
			fileData: null,
			hasPendindField:false,
		});
	},

	getLength(){
		return this.state.length++
	},

	editFunc(id,bool){
		this.state.fields.map( (fielditem, i) => {
			if (id==i){
				fielditem.edit=bool
			}else{
				fielditem.edit=false
			}
		})
		this.setState({
			fields: this.state.fields,
			newField:false,
			hasPendindField: false,
		})
		return this.state.fields[id].isText ? null : this.state.fields[id].fileLink;
	},

	deleteFunc(id){
		Modal.confirmCustom(() => {
			Modal.hide();
			this.state.fields.map( (fielditem, index) => {
				if (id==index){
					this.state.fields.splice(index,1)
				}
			});
			this.setState({
				fields: this.state.fields,
				hasPendindField: false,
			});
		}, Messages.get("label.msg.deleteField"),()=>{Modal.hide()});
	},

	setItem(index,item){
		this.state.fields.map( (fielditem, i) => {
			if (index==i){
				fielditem.name= item.name,
				fielditem.type= item.type,
				fielditem.label= item.label,
				fielditem.value= item.value,
				fielditem.description= item.description,
				fielditem.isText= item.isText,
				fielditem.fileLink = item.fileLink
				fielditem.edit=false
			}
		})
		this.setState({
			fields: this.state.fields
		})
	},

	cancelWrapper(evt) {
		evt.preventDefault();

		for (var i = 0; i < this.getField().length; i++) {
			if (this.refs[this.getField().name])
				this.refs[this.getField().name].refs.formAlertError.textContent = "";
		}


		this.onCancel();
		this.context.router.push("/forrisco/policy/" + this.props.params.policyId + "/item/"+this.props.params.itemId);
	},

	renderArchivePolicy() {
		return (
			<ul className="dropdown-menu">
				<li>
					<a onClick={this.deleteLevelAttribute}>
						<span className="mdi mdi-pencil disabledIcon" title={Messages.get("label.title.unableArchivedPlan")}>
							<span id="menu-levels">	{Messages.getEditable("label.title.unableArchivedPlan","fpdi-nav-label")} </span>
						</span>
					</a>
				</li>
			</ul>
		);

	},

	renderUnarchivePolicy() {
		if(this.state.info){
			return (<ul id="level-menu" className="dropdown-menu">
			<li>
				<Link
					to={"/forrisco/policy/"+this.props.params.policyId+"/edit"}>
						<span className="mdi mdi-pencil cursorPointer" title={Messages.get("label.title.editPolicy")}>
						<span id="menu-levels"> {"Editar Política"/*Messages.getEditable("label.title.editPolicy","fpdi-nav-label")*/} </span>
						</span>
				</Link>
			</li>
			<li>
				<Link
					to={"/forrisco/policy/"+this.props.params.policyId+"/item/"+this.props.params.itemId}//this.state.model.get("id")}
					onClick={this.deleteItem}>
					<span className="mdi mdi-delete cursorPointer" title={Messages.get("label.deletePolicy")}>
						<span id="menu-levels"> {"Deletar Política" /*Messages.getEditable("label.deletePolicy","fpdi-nav-label")*/} </span>
					</span>
				</Link>
			</li>
			</ul>);

		}else{
			return (
				<ul id="level-menu" className="dropdown-menu">
					<li>
						<Link
							to={"/forrisco/policy/"+this.props.params.policyId+"/item/"+this.props.params.itemId}
							onClick={this.changeVizualization}>
							<span className="mdi mdi-pencil cursorPointer" title={Messages.get("label.title.editInformation")}>
								<span id="menu-levels"> {Messages.getEditable("label.title.editInformation","fpdi-nav-label")} </span>
							</span>
						</Link>
					</li>
					{this.state.undeletable ?
					<li>
						<Link
							to={"/forrisco/policy/"+this.props.params.policyId+"/item/"+this.props.params.itemId}>
							<span className="mdi mdi-delete disabledIcon cursorPointer" title={Messages.get("label.notDeletedHasChild")}>
								<span id="menu-levels"> {Messages.getEditable("label.deleteItem","fpdi-nav-label")}</span>
							</span>
						</Link>
					</li>
					:
					<li>
						<Link
							to={"/forrisco/policy/"+this.props.params.policyId+"/item/"+this.props.params.itemId}//this.state.model.get("id")}
							onClick={this.deleteItem}>
							<span className="mdi mdi-delete cursorPointer" title={Messages.get("label.deleteItem")}>
								<span id="menu-levels"> {Messages.getEditable("label.deleteItem","fpdi-nav-label")} </span>
							</span>
						</Link>
					</li>
					}
				</ul>
			);
		}
	},

	renderBreadcrumb() {
		return
		return(
			<div>
				<span>
					<Link className="fpdi-breadcrumb fpdi-breadcrumbDivisor"
						to={'/forrisco/policy/'+this.context.policy.id}
						title={this.context.policy.name}>{this.context.policy.name.length > 15 ? this.context.policy.name.substring(0, 15)+"..." : this.context.policy.name.substring(0, 15)
					}</Link>
					<span className="mdi mdi-chevron-right fpdi-breadcrumbDivisor"></span>
				</span>
				<span className="fpdi-breadcrumb fpdi-selectedOnBreadcrumb">
					{this.state.title > 15 ? this.state.title.substring(0, 15)+"..." : this.state.title.substring(0, 15)}
				</span>
			</div>
		);
	},

	onSubmit(event) {
		event && event.preventDefault();

		// confirma se ha algum campo de edição ou cadastro de novo item aberto
		const editingFields = _.filter(this.state.fields, field => field.edit);
		if (this.state.newField || editingFields.length > 0) {
			const msg = this.state.newField
				? 'As alterações inseridas no novo campo ainda não foram confirmadas. Confirme-as primeiro para salvar a edição'
				: 'As alterações feitas ainda não foram confirmadas. Confirme-as primeiro para salvar a edição';
			Modal.alert(() => {
				Modal.hide();
			}, msg);
			this.setState({
				hasPendindField: true,
			});
			return;
		}

		if(this.state.itemModel){
			ItemStore.dispatch({
				action: ItemStore.ACTION_CUSTOM_UPDATE,
				data: {
					id: this.state.itemModel.attributes.id,
					name: this.refs.newItemForm['field-description'].value,
					fieldItem: this.state.fields
				}
			});
		} else {
			var validation = Validate.validationNewItem(this.refs.newItemForm);

			if (validation.errorField) {
				this.context.toastr.addAlertError(Messages.get("label.error.form"));
			} else {
				ItemStore.dispatch({
					action: ItemStore.ACTION_NEW_ITEM,
					data: {
						name: validation.titulo.s,
						description: "",
						policy: this.context.policy
					}
				});
			}
		}
	},

	render() {
		if (this.state.loading) {
			return <LoadingGauge />;
		}

		let showButtons = !this.state.vizualization;

		if (this.state.vizualization) {
			return (
				<div>
					{this.state.itemModel ? this.renderBreadcrumb() : ""}
					<div className="fpdi-card fpdi-card-full floatLeft">
						<h1>
							{
								(this.state.info && this.state.policyModel)
								? this.state.policyModel.data.name
								: this.state.itemModel.attributes.name
							}
							{
								(this.context.roles.ADMIN ||
									_.contains(this.context.permissions, PermissionsTypes.FORRISCO_MANAGE_POLICY_PERMISSION))
								&&
								<span className="dropdown">
									<a
										className="dropdown-toggle"
										data-toggle="dropdown"
										aria-haspopup="true"
										aria-expanded="true"
										title={Messages.get("label.actions")}
										>
										<span className="sr-only">{Messages.getEditable("label.actions","fpdi-nav-label")}</span>
										<span className="mdi mdi-chevron-down" />
									</a>
									{this.context.policy.archived ? this.renderArchivePolicy() : this.renderUnarchivePolicy()}
								</span>
							}
						</h1>

						{
							this.getFields().map((fielditem, index) => {
								if (fielditem.type ==  AttributeTypes.TEXT_AREA_FIELD) {
									return (
										<div>
											<VerticalForm
												vizualization={this.state.vizualization}
												onCancel={this.onCancel}
												onSubmit={this.onSubmit}
												fields={[fielditem]}
												submitLabel={Messages.get("label.submitLabel")}
												//store={ItemStore}
												//ref='planRegisterForm'
											/>
										</div>
									);
								} else {
									return (
										<div>
											<label className="fpdi-text-label">{fielditem.value}</label>
											<div className="panel panel-default">
												<table className="budget-field-table table">
													<tbody>
														<tr>
															<td className="fdpi-table-cell">
																<a target="_blank" rel="noopener noreferrer" href={safeUrl(fielditem.fileLink)}>
																	{fielditem.description || fielditem.value}</a>
															</td>
														</tr>
													</tbody>
												</table>
											</div>
										</div>
									);
								}
							})
						}
					<br/>


					</div>
				</div>
			);
		} else {
			//editar
			return (
				<div>
					<form onSubmit={this.onSubmit} ref="newItemForm">
						{this.state.itemModel ? this.renderBreadcrumb() : ""}
						<div className="fpdi-card fpdi-card-full floatLeft">
							<h1>
								{this.state.title}
							</h1>

							{//título
							}

							<AttributeInput
								fieldDef={this.getField()}
								undeletable={false}
								vizualization={this.props.vizualization}
							/>

							{//campos
							}

							{this.state.fields && (this.state.fields.length > 0)
								?
								this.state.fields.map((fielditem, index) => {
									if (fielditem.type ==  AttributeTypes.TEXT_AREA_FIELD) {
										//fielditem.name=fielditem.name
										//fielditem.value=fielditem.label
										fielditem.isText=true;
										return (
											<div key={fieldKey(fielditem)}>
												<FieldItemInput
													vizualization={!this.props.vizualization}
													deleteFunc={this.deleteFunc}
													editFunc={this.editFunc}
													setItem={this.setItem}
													fields={this.state.fields}
													reset={this.reset}
													field={fielditem}
													index={index}
													getLength={this.getLength}
													buttonsErrorMark={this.state.hasPendindField}
												/>
											</div>
										)
									} else if (fielditem.type ==  AttributeTypes.ATTACHMENT_FIELD) {
										fielditem.isText=false;
										return (
											<div key={fieldKey(fielditem)}>
												<FieldItemInput
													vizualization={!this.props.vizualization}
													deleteFunc={this.deleteFunc}
													editFunc={this.editFunc}
													setItem={this.setItem}
													fields={this.state.fields}
													reset={this.reset}
													field={fielditem}
													index={index}
													getLength={this.getLength}
													buttonsErrorMark={this.state.hasPendindField}
												/>
											</div>
										);
									}
								})
								:""}


							{//Adicioonar novo campo
							}

							{this.state.newField
								?
								<FieldItemInput
									//key={this.getLength()}
									vizualization={this.props.vizualization}
									deleteFunc={this.deleteFunc}
									editFunc={this.editFunc}
									setItem={this.setItem}
									fields={this.state.fields}
									reset={this.reset}
									getLength={this.getLength}
									buttonsErrorMark={this.state.hasPendindField}
								/>
								:
								(
									((this.context.roles.MANAGER || _.contains(this.context.permissions, PermissionsTypes.MANAGE_DOCUMENT_PERMISSION)) && this.props.params.policyId)  // && !this.state.model.preTextSection) ?
									?
									<button onClick={this.tweakNewField} id="addIconDocument" className="btn btn-sm btn-neutral marginTop20">
										<span className="mdi mdi-plus" /> {Messages.get("label.addNewField")}
									</button>
									:
									""
								)
							}


							<br/><br/><br/>
							{showButtons ? (!!this.props.blockButtons?
								<div className="form-group">
										<button type="submit" className="btn btn-success btn-block">{this.state.submitLabel}</button>
										{!this.props.hideCanel?	(
												!this.props.cancelUrl ?
												<button className="btn btn-default  btn-block" onClick={this.cancelWrapper}>
													{this.state.cancelLabel}
												</button>
												: <Link to={this.props.cancelUrl} className="btn btn-default btn-block">{this.state.cancelLabel}</Link>
											)
										:""	}
									</div>
									:
									<div className="form-group text-left">
										<button type="submit" className="btn btn-sm btn-success">{this.state.submitLabel}</button>
										{!this.props.hideCanel ?
											(!this.props.cancelUrl
												?
												<button className="btn btn-sm btn-default" onClick={this.cancelWrapper}>{this.state.cancelLabel}</button>
												:
												<Link className="btn btn-sm btn-default" to={this.props.cancelUrl}>{this.state.cancelLabel}</Link>
											)
										:""}
									</div>
								):""}
						</div>
					</form>
				</div>
			);
		}
	}
});
