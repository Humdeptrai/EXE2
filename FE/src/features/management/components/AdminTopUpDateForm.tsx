import { useEffect, useRef, useState, type FormEvent } from "react";
import api from "../../../config/axios";
import type { ApiResponse } from "../../../types/api";
import UserNotice from "../../../components/feedback/UserNotice";
import { getApiErrorMessage } from "../../auth/utils/apiError";
import OperatorModal from "./OperatorModal";
type DateInfo={orderCode:number;transactionAt:string;creditedAt:string;originalCreditedAt:string|null;timeZone:string};
export default function AdminTopUpDateForm({order,onClose,onSaved}:{order:string;onClose:()=>void;onSaved:()=>void}){
 const [data,setData]=useState<DateInfo|null>(null),[time,setTime]=useState(""),[reason,setReason]=useState(""),[error,setError]=useState(""),[busy,setBusy]=useState(false),[revision,setRevision]=useState(0);
 const lock=useRef(false);
 useEffect(()=>{const c=new AbortController();void api.get<ApiResponse<DateInfo>>(`/admin/topups/${order}/date`,{signal:c.signal}).then(r=>{if(!c.signal.aborted){setData(r.data.result);setTime(r.data.result.transactionAt);setError("");}}).catch(e=>{if(!c.signal.aborted)setError(getApiErrorMessage(e,"Không tải được ngày giao dịch."));});return()=>c.abort();},[order,revision]);
 async function save(e:FormEvent){e.preventDefault();if(!data||lock.current||!reason.trim()||!time)return;lock.current=true;setBusy(true);setError("");try{await api.patch(`/admin/topups/${order}/date`,{transactionAt:time,expectedCreditedAt:data.creditedAt,reason:reason.trim()});onSaved();}catch(e){setError(getApiErrorMessage(e,"Không lưu được ngày giao dịch. Tải lại để tránh ghi đè thay đổi khác."));}finally{lock.current=false;setBusy(false);}}
 return <OperatorModal title="Chỉnh ngày giao dịch nạp tiền" onClose={()=>{if(!lock.current)onClose();}}>{error&&<UserNotice error message={error}/>}<p>Đơn nạp #{order}. Áp dụng cho lịch sử nạp, sổ ví và biểu đồ ngày/tháng. Số tiền và số dư ví không đổi.</p>{data&&<form onSubmit={save}><fieldset disabled={busy}><p className="op-muted">Múi giờ: {data.timeZone}. Ngày thanh toán gốc được giữ để đối soát. Có thể chọn cả ngày quá khứ và tương lai.</p><label>Ngày giờ giao dịch<input type="datetime-local" step="1" required value={time} onChange={e=>setTime(e.target.value)}/></label><label>Lý do<textarea required maxLength={500} value={reason} onChange={e=>setReason(e.target.value)}/></label><div className="op-modal-actions"><button className="op-button" disabled={!reason.trim()}>{busy?"Đang lưu…":"Lưu ngày và cập nhật thống kê"}</button></div></fieldset></form>}<button className="op-button secondary" disabled={busy} onClick={()=>{setData(null);setRevision(v=>v+1);}}>Tải lại ngày mới nhất</button></OperatorModal>;
}
