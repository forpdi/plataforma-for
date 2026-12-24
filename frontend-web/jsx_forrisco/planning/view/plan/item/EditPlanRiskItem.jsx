import React from "react";
import { fieldKey, saveError } from "forpdi/jsx_forrisco/core/util/itemField.js";
import PlanRiskItemField from "forpdi/jsx_forrisco/planning/widget/planrisk/item/PlanRiskItemField.jsx";
import PlanRiskItemStore from "forpdi/jsx_forrisco/planning/store/PlanRiskItem.jsx"
import AttributeTypes from "forpdi/jsx/planning/enum/AttributeTypes";
import VerticalInput from "forpdi/jsx/core/widget/form/VerticalInput.jsx";
import Modal from "forpdi/jsx/core/widget/Modal";
import Messages from "forpdi/jsx/core/util/Messages";
import $ from "jquery";
import LoadingGauge from "forpdi/jsx/core/widget/LoadingGauge.jsx";
import _ from "underscore";

export default React.createClass({
	contextTypes: {
		accessLevel: React.PropTypes.number.isRequired,
		roles: React.PropTypes.object.isRequired,
		router: React.PropTypes.object,
		toastr: React.PropTypes.object.isRequired,
		tabPanel: React.PropTypes.object,
		permissions: React.PropTypes.array.isRequired,
	},

	getInitialState() {
		return {
			isLoading: false,
			cancelLabel: "Cancelar",
			submitLabel: "Salvar",
			vizualization: false,
			hasPendindField: false,
			formFields: [],
			itemTitle: '',
			itemDescription: ''
		};
	},

	componentDidMount() {
		this.getFields();
		PlanRiskItemStore.on('itemUpdated', this.onUpdated, this);
	},

	onUpdated(response) {
		const error = saveError(response, Messages.get("label.errorUpdatedItem"));
		if (error) {
			this.context.toastr.addAlertError(error);
			this.setState({isLoading: false}); // volta ao formulário, com o que foi digitado
			return;
		}
		PlanRiskItemStore.dispatch({
			action: PlanRiskItemStore.ACTION_DETAIL_ITEM,
			data: {
				id: response.data.id
			},
		});
		this.context.toastr.addAlertSuccess('Informações Atualizadas com Sucesso');
		this.props.offEdit();
	},

	componentWillUnmount() {
		PlanRiskItemStore.off(null, null, this)
	},

	getFields() {
		var formFields = [{
			name: 'description',
			type: AttributeTypes.TEXT_FIELD,
			placeholder: "Título do Item",
			maxLength: 100,
			label: "Título",
			required: true,
			value: this.props.itemTitle,
			editInstance: false,
			onChange: this.setTitleValue,
		}];

		this.props.fieldsValues.map(editableFields => {
			formFields.push(_.clone(editableFields)); // cancelar descarta as alterações
		});

		this.setState({
			formFields: formFields,
			itemTitle: formFields[0].value,
			itemDescription: formFields[0].value
		});
	},

	setTitleValue() {
		var value = $('#field-description').val();
		this.setState({
			itemTitle: value,
			itemDescription: value
		})
	},

	deleteFields(id) {
		Modal.confirmCustom( () => {
			Modal.hide();
			this.state.formFields.map( (fieldItem, index) => {
				if (id === index) {
					this.state.formFields.splice(index, 1)
				}
			});

			this.setState({
				formFields: this.state.formFields
			})
		}, Messages.get("label.msg.deleteField"),()=>{Modal.hide()});
	},

	//Ativa Instancia de Edição Pra um Item
	editFields(id, bool){
		this.state.formFields.map( (fieldItem, index) => {
			if (id === index){
				fieldItem.editInstance = bool
			}else{
				fieldItem.editInstance = false
			}
		});

		this.setState({
			formFields: this.state.formFields,
			hasPendindField: false,
			vizualization: false
		})
	},

	//Confirma as edições no campo
	setFieldValue(field, id) {
		this.state.formFields.map( (fieldItem, index) => {
			if (id === index) {
				fieldItem = field;
				fieldItem.editInstance = false;
			}
			this.state.formFields[index] = fieldItem;
		});

		this.setState({
			formFields: this.state.formFields
		});
	},

	toggleFields() {
		this.state.formFields.map( (fieldItem, index) => {
			fieldItem.editInstance = false
		});
		this.setState({
			vizualization: true,
		});
	},

	onSubmit(event) {
		event.preventDefault();

		// confirma se ha algum campo de edição ou cadastro de novo item aberto
		const editingFields = _.filter(this.state.formFields, field => field.editInstance);
		if (this.state.vizualization || editingFields.length > 0) {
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

		const formData = new FormData(event.target.form || event.target);

		if (formData.get('description') === '') {
			this.context.toastr.addAlertError(Messages.get("label.error.form"));
			return false;
		}

		this.setState({isLoading: true});
		this.state.formFields[0].value = this.state.itemTitle;

		var submitFields = [];
		this.state.formFields.slice(1).map( (field, index) => { // o primeiro é o título
			delete field.editInstance;

			submitFields.push({
				name: field.fieldName,
				type: field.type,
				description: field.fieldContent,
				fileLink: field.fileLink,
				isText: field.isText
			})
		});

		this.dispatchSubmit(this.state.itemTitle, this.state.itemDescription, this.props.itemId, submitFields,);
	},

	dispatchSubmit(itemTitle, itemDescription, itemId, submitFields) {
		PlanRiskItemStore.dispatch({
			action: PlanRiskItemStore.ACTION_UPDATE_ITEM,
			data: {
				planRiskItem: {
					name: itemTitle,
					description: itemDescription,
					id: itemId,
					planRisk: {
						id: this.props.planRiskId
					},
					planRiskItemField: submitFields
				},
			}
		});
	},

	onCancel(event) {
		event.preventDefault();
		this.props.offEdit();
		this.context.router.push("/forrisco/plan-risk/" + this.props.planRiskId + "/item/"+this.props.itemId);
	},

	render() {
		if (this.state.isLoading === true) {
			return <LoadingGauge/>;
		}

		return (
			<div>
				<form onSubmit={this.onSubmit} ref="editPlanRiskItemForm">
					{
						this.state.formFields.map((field, index) => {

							if(index == 0){
								//Título do Item
								return (
									<div key={index}>
										{<VerticalInput
											key={index}
											fieldDef={field}
											/*fieldDef={{
												name: "123",//field.fieldName,
												value: field.fieldValue,
												fileLink: field.fileLink,
												isText: field.isText,
												required: field.required}}*/
										/>
										}
									</div>
								)
							}

							// Se for um campo (Area de texto ou IMG) do Item
							//if (field.fieldContent) {

								// if(field.isText === true) {
								// 	field.fieldContent = field.fieldContent.replace(/(?:<style.+?>.+?<\/style>|<script.+?>.+?<\/script>|<(?:!|\/?[a-zA-Z]+).*?\/?>)/g, "");
								// }

								// Recupera todos os campos do Item
								//if(field.editInstance !== true) {
									return (
										<div key={fieldKey(field)}>
											<PlanRiskItemField
												getFields={this.getFields}
												deleteFields={this.deleteFields}
												editFields={this.editFields}
												setFieldValue={this.setFieldValue}
												index={index}
												field={field}
												isEditable={false}
												buttonsErrorMark={this.state.hasPendindField}
											/>
										</div>
									)
								//}

								//Entra na Instancia de Edição dos campos de um item
							/*	if(field.editInstance === true) {
									return (
										<div key={fieldKey(field)}>
											<PlanRiskItemField
												getFields={this.getFields}
												deleteFields={this.deleteFields}
												editFields={this.editFields}
												setFieldValue={this.setFieldValue}
												index={index}
												field={field}
												isEditable={false}
											/>
										</div>
									)
								}*/
							//}

						})
					}

					{
						//Adicionar novo campo aos campos já existentes
						this.state.vizualization === true ?
							<div>
								<PlanRiskItemField
									fields={this.state.formFields}
									vizualization={this.state.vizualization}
									setFieldValue={this.setFieldValue}
									editFields={this.editFields}
									getFields={this.getFields}
									toggle={this.toggleFields}
									buttonsErrorMark={this.state.hasPendindField}
								/>
							</div>

								:

							/* Botão de dicionar Novo Campo */
							<div>
								<button onClick={this.toggleFields} className="btn btn-sm btn-neutral marginTop20">
									<span className="mdi mdi-plus"/> {Messages.get("label.addNewField")}
								</button>
							</div>

					}

					<br/><br/><br/>
					<div className="form-group">
						<button type="submit" className="btn btn-sm btn-success" onClick={this.onSubmit}>{this.state.submitLabel}</button>
						<button className="btn btn-sm btn-default"
								onClick={this.onCancel}>{this.state.cancelLabel}</button>
					</div>

				</form>
			</div>
		)
	}
})
