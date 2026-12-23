import type { LocalOrg } from "../../localorg/utils/localorg";
import type { Role } from "../../role/utils/role";

//用户条件查询的封装
export interface user {
  id?: string;
  ctime?: string;
  etime?: string;
  cuserkey?: string;
  euserkey?: string;
  password?: string;
  type?: string;
  loginname?: string;
  name?: string;
  state?: string;
  note?: string;
  orgid?: string;
  photoid?: string;
  roles?: Array<Role>;
  orgs?: Array<LocalOrg>;
  ips?:string;
}
