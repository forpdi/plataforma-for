import React from "react";
import ReactTable from 'react-table';
import "react-table/react-table.css";
import _ from 'underscore';
import { Button } from 'react-bootstrap';

import RiskStore from "forpdi/jsx_forrisco/planning/store/Risk.jsx";
import UserStore from 'forpdi/jsx/core/store/User.jsx';
import VerticalInput from "forpdi/jsx/core/widget/form/VerticalInput.jsx";
import PermissionsTypes from "forpdi/jsx/planning/enum/PermissionsTypes.json";
import TablePagination from "forpdi/jsx/core/widget/TablePagination.jsx";
import { MED_PAGE_SIZE } from "forpdi/jsx/core/util/const.js";
import Modal from "forpdi/jsx/core/widget/Modal.jsx";

const NEW_ROW = "new";

export default React.createClass({
	contextTypes: {
		roles: React.PropTypes.object.isRequired,
		permissions: React.PropTypes.array.isRequired,
		toastr: React.PropTypes.object.isRequired,
	},

	getInitialState() {
		return {
			data: [],
			dataTotal: null,
			users: [],
			action: null,
			editing: null, // o id da ação em edição, ou NEW_ROW
			attempts: 0,
			isLoading: true,
		}
	},

	componentDidMount() {
		RiskStore.on('preventiveActionsListed', (response) => {
			if (response !== null) {
				this.setState({
					data: response.data || [],
					dataTotal: response.total,
					isLoading: false,
					editing: null,
				});
			}
		}, this);

		RiskStore.on('preventiveActionCreated', (response) => {
			if (response.data) {
				this.context.toastr.addAlertSuccess("Ação de prevenção cadastrada com sucesso.");
				this.setState({
					isLoading: true,
				});
				this.getData(this.props.risk.id);
			} else {
				this.context.toastr.addAlertError(response.msg || "Erro ao cadastrar ação de prevenção.");
			}
		}, this);

		RiskStore.on('preventiveActionDeleted', (response) => {
			if (response.success) {
				this.context.toastr.addAlertSuccess("Ação de prevenção excluída com sucesso.");
				this.setState({
					isLoading: true,
				});
				this.getData(this.props.risk.id);
			} else {
				this.context.toastr.addAlertError("Erro ao excluir ação de prevenção.");
			}
		}, this);

		RiskStore.on('preventiveActionUpdated', (response) => {
			if (response.success) {
				this.context.toastr.addAlertSuccess("Ação de prevenção atualizada com sucesso.");
				this.setState({
					isLoading: true,
				});
				this.getData(this.props.risk.id);
			} else {
				this.context.toastr.addAlertError(response.msg || "Erro ao atualizar ação de prevenção.");
				this.setState({ attempts: this.state.attempts + 1 }); // desmarca o que não foi gravado
			}
		}, this);

		UserStore.on('retrieve-user', (response) => {
			const users = response.data;
			if (response.data) {
				this.setState({
					users: response.data,
					action: {
						risk: this.props.risk,
						user: users.length > 0 ? users[0] : null,
					},

				});
			} else {
				this.context.toastr.addAlertError("Erro ao recuperar os usuários da companhia");
			}
		}, this);
		this.refresh(this.props.risk.id)
	},

	componentWillReceiveProps(newProps) {
		if (this.props.risk.id !== newProps.risk.id) {
			this.refresh(newProps.risk.id)
		}
	},

	componentWillUnmount() {
		RiskStore.off(null, null, this);
		UserStore.off(null, null, this);
	},

	isPermissionedUser() {
		return (this.context.roles.MANAGER ||
			_.contains(this.context.permissions, PermissionsTypes.FORRISCO_MANAGE_RISK_PERMISSION)
		);
	},

	refresh(riskId){
		this.getData(riskId);
		UserStore.dispatch({
			action: UserStore.ACTION_RETRIEVE_USER,
			data: {
				page: 1,
				pageSize: 500,
			},
		});
	},

	getData(riskId, page = 1, pageSize = MED_PAGE_SIZE) {
		RiskStore.dispatch({
			action: RiskStore.ACTION_LIST_PREVENTIVE_ACTIONS,
			data: {
				riskId,
				page,
				pageSize,
			},
		});
		this.refs['preventive-actions-pagination'] && this.refs['preventive-actions-pagination'].setState({
			page,
			pageSize,
		});
	},

	pageChange(page, pageSize) {
		this.getData(this.props.risk.id, page, pageSize);
	},

	edit(row) {
		this.setState({
			editing: row.id || NEW_ROW,
			action: {
				...row,
				risk: this.props.risk,
			},
		});
	},

	insertNewRow() {
		if (this.state.editing === null) {
			this.edit({ user: this.state.users.length > 0 ? this.state.users[0] : null, accomplished: false });
		}
	},

	cancel() {
		this.setState({ editing: null });
	},

	/** As chaves separam os campos de cada ação: a tabela reaproveitaria os da mesma posição. */
	renderForm(row) {
		const id = row.id || NEW_ROW;
		return {
			action: <VerticalInput
				className="padding7"
				fieldDef={{
					name: "new-preventive-action-action",
					type: "textarea",
					rows: "3",
					value: row.action,
					onChange: this.actionChangeHandler
				}}
			/>,
			user: {
				name: <VerticalInput
					fieldDef={{
						name: "new-preventive-action-user",
						type: "select",
						options: _.map(this.state.users, user => user.name),
						keepValue: true,
						renderDisplay: value => value,
						value: row.user ? row.user.name : undefined,
						onChange: this.userChangeHandler
					}}
				/>
			},
			accomplished: <VerticalInput
				key={"accomplished-" + id}
				className="padding7 accomplishment-radio"
				fieldDef={{
					name: "new-preventive-action-accomplishment",
					type: "radio",
					options: [{ label: "Sim", value: true }, { label: "Não", value: false }],
					valueField: 'value',
					value: !!row.accomplished,
					renderDisplay: value => value.label,
					onClick: this.accomplishmentChangeHandler
				}}
			/>,
			tools: <div className="row-tools-box">
				<span
					className="mdi mdi-check btn btn-sm btn-success"
					title="Salvar"
					onClick={row.id ? () => this.updatePreventiveAction(this.state.action) : this.newPreventiveAction}
				/>
				<span
					className="mdi mdi-close btn btn-sm btn-danger"
					title="Cancelar"
					onClick={this.cancel}
				/>
			</div>,
		};
	},

	rows() {
		const rows = this.state.data.map(row => row.id === this.state.editing ? this.renderForm(row) : {
			...row,
			accomplished: this.renderAccomplishmentOnList(row),
			tools: this.isPermissionedUser() ? this.renderRowTools(row) : null,
		});
		return this.state.editing === NEW_ROW ? [this.renderForm({ user: this.state.users[0] }), ...rows] : rows;
	},

	newPreventiveAction() {
		if (!this.state.action.user) {
			this.context.toastr.addAlertError("É necessário que seja selecionado um usuário responsável");
			return;
		}
		RiskStore.dispatch({
			action: RiskStore.ACTION_NEW_PREVENTIVE_ACTION,
			data: {
				action: {
					...this.state.action,
				},
			},
		});
	},

	deletePreventiveAction(id) {
		var msg = "Você tem certeza que deseja excluir esta Ação Preventiva?"
		Modal.confirmCustom(() => {
			Modal.hide();
			RiskStore.dispatch({
				action: RiskStore.ACTION_DELETE_PREVENTIVE_ACTION,
				data: {
					actionId: id,
				},
			});
		}, msg, () => {
			Modal.hide()
		});
	},

	updatePreventiveAction(action) {
		RiskStore.dispatch({
			action: RiskStore.ACTION_UPDATE_PREVENTIVE_ACTION,
			data: {
				action,
			},
		});
	},


	actionChangeHandler(e) {
		this.setState({
			action: {
				...this.state.action,
				action: e.target.value,
			}
		});
	},

	userChangeHandler(e) {
		const idx = e.target.options.selectedIndex;
		this.setState({
			action: {
				...this.state.action,
				user: this.state.users[idx],
			}
		});
	},

	accomplishmentChangeHandler(e) {
		this.setState({
			action: {
				...this.state.action,
				accomplished: String(e.target.value) === "true",
			}
		});
	},

	renderAccomplishmentOnList(row) {
		return (
			this.isPermissionedUser() && this.state.editing === null
				? <VerticalInput
					key={"accomplished-" + row.id + "-" + this.state.attempts}
					className="accomplishment-radio"
					fieldDef={{
						name: "new-preventive-action-accomplishment" + row.id,
						type: "radio",
						options: [{ label: "Sim", value: true }, { label: "Não", value: false }],
						valueField: 'value',
						value: row.accomplished,
						renderDisplay: value => value.label,
						onClick: e => this.updatePreventiveAction({ ...row, accomplished: String(e.target.value) === "true" }),
					}}
				/>
				: <span>{row.accomplished ? 'Sim' : 'Não'}</span>
		);
	},

	renderRowTools(row) {
		return (
			<div className="row-tools-box">
				<button
					className="row-button-icon"
					onClick={() => this.state.editing === null && this.edit(row)}
				>
					<span className="mdi mdi-pencil" />
				</button>
				<button
					className="row-button-icon"
					onClick={() => this.deletePreventiveAction(row.id)}
				>
					<span className="mdi mdi-delete" />
				</button>
			</div>
		);
	},

	render() {
		if(!this.props.visualization){
			return <div></div>
		}

		const columns = [{
			Header: 'Ação',
			accessor: 'action',
			minWidth: 200,
		},{
			accessor: 'user.name',
			Header: 'Responsável',
			minWidth: 150,
		}, {
			Header: 'Ação realizada?',
			accessor: 'accomplished',
			minWidth: 100,
		}, {
			Header: '',
			accessor: 'tools',
			sortable: false,
			width: 100,
		}];
		const rows = this.rows();
		return (
			<div className="general-table">
				<div className='table-outter-header'>
					AÇÕES DE PREVENÇÃO
					{
						this.isPermissionedUser() &&
						<Button bsStyle="info" onClick={this.insertNewRow} >Novo</Button>
					}
                </div>
				<ReactTable
					data={rows}
					columns={columns}
					showPagination={false}
					loading={false}
					resizable={true}
					pageSize={rows.length}
					NoDataComponent={() =>
						<div className="rt-td">
							Nenhuma ação de prevenção cadastrada
						</div>
					}
				/>
				<TablePagination
					ref='preventive-actions-pagination'
					defaultPageSize={MED_PAGE_SIZE}
					total={this.state.dataTotal}
					onChangePage={this.pageChange}
					tableName={"preventive-actions-table"}
				/>
			</div>
		)
	}
});
