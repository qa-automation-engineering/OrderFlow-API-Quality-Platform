package io.orderflow.inventory;

import io.orderflow.runtime.QueryPage;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly=true)
public class InventoryQueries {
    private final JdbcTemplate db;
    public InventoryQueries(JdbcTemplate db){this.db=db;}
    public List<Map<String,Object>> catalog(QueryPage page){
        return db.queryForList("select sku,name from stock order by sku limit ? offset ?",page.limit(),page.offset());
    }
    public List<Map<String,Object>> available(int minimum,QueryPage page){
        if(minimum<1||minimum>1000)throw new IllegalArgumentException("Invalid minimum quantity");
        return db.queryForList("select sku,available,reserved,sold from stock where available>=? order by sku limit ? offset ?",minimum,page.limit(),page.offset());
    }
    public Map<String,Object> summary(){
        return db.queryForMap("select count(*) as sku_count,coalesce(sum(available),0) as available,coalesce(sum(reserved),0) as reserved,coalesce(sum(sold),0) as sold from stock");
    }
    public List<InventoryService.ReservationView> reservations(String sku,String status,QueryPage page){
        if(sku==null||sku.isBlank()||sku.length()>64||!Set.of("HELD","RELEASED","COMMITTED","REJECTED").contains(status))
            throw new IllegalArgumentException("Invalid reservation filter");
        return db.query("select order_id,sku,quantity,status from reservations where sku=? and status=? order by order_id limit ? offset ?",
            (r,i)->new InventoryService.ReservationView(r.getObject(1,java.util.UUID.class),r.getString(2),r.getInt(3),r.getString(4)),sku,status,page.limit(),page.offset());
    }
}
